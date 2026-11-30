package dev.whitedev.jpi.agent.search;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class TargetSearch {
    public interface Source {
        String identifier(Class<?> type);

        String loader(Class<?> type);

        byte[] bytes(Class<?> type);

        default long revision(Class<?> type) {
            return 0;
        }
    }

    private static final int RESULT_LIMIT = 200;
    private static final int CLASS_LIMIT = 100000;
    private static final int BYTECODE_CLASS_LIMIT = 5000;
    private static final long BYTE_BUDGET = 64L * 1024 * 1024;
    private static final int MAX_RESPONSE_CHARS = 6 * 1024 * 1024;
    private final ClassSearchIndex index = new ClassSearchIndex();

    public static String search(Class<?>[] loaded, String query, Source source) throws IOException {
        return new TargetSearch().query(loaded, query, source);
    }

    public synchronized String query(Class<?>[] loaded, String query, Source source) throws IOException {
        boolean symbolsOnly = query != null && query.startsWith("symbols\n");
        String value = query == null ? "" : (symbolsOnly ? query.substring("symbols\n".length()) : query).trim();
        if (value.length() < 2 || value.length() > 200 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0
                || value.indexOf('\0') >= 0)
            throw new IOException("Search Everything requires 2 to 200 characters without line breaks");
        return new Query(value, symbolsOnly).run(loaded, source);
    }

    private final class Query {
        private final String[] terms;
        private final boolean symbolsOnly;
        private final StringBuilder rows = new StringBuilder();
        private final Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        private final Set<String> seen = new HashSet<String>();
        private final Set<String> truncated = new HashSet<>();
        private final long deadline = System.nanoTime() + 5_000_000_000L;
        private int inspected;
        private int reads;
        private int unavailable;
        private long bytes;

        private Query(String query, boolean symbolsOnly) {
            terms = query.toLowerCase(Locale.ROOT).split("\\s+");
            this.symbolsOnly = symbolsOnly;
            for (String kind : new String[]{"CLASSES", "METHODS", "FIELDS", "STRINGS"}) counts.put(kind, 0);
        }

        private String run(Class<?>[] loaded, final Source source) {
            Class<?>[] catalog = Arrays.copyOf(loaded, Math.min(CLASS_LIMIT, loaded.length));
            index.retain(new HashSet<>(Arrays.asList(catalog)));
            List<Candidate> candidates = new ArrayList<>();
            for (Class<?> type : catalog) {
                if (!type.isArray() && !type.isPrimitive())
                    candidates.add(new Candidate(type, matches(type.getName())));
            }
            candidates.sort(Comparator.comparing((Candidate item) -> !item.matches)
                    .thenComparing(item -> item.type.getClassLoader() == null)
                    .thenComparing(item -> item.type.getName()));
            boolean partial = false;
            for (Candidate candidate : candidates) {
                Class<?> type = candidate.type;
                String owner = type.getName();
                boolean ownerMatches = candidate.matches;
                String id = source.identifier(type);
                String loader = source.loader(type);
                if (ownerMatches) hit("CLASSES", id, owner, "", "", loader, owner);
                if (inspected >= BYTECODE_CLASS_LIMIT || System.nanoTime() >= deadline) {
                    partial = true;
                    continue;
                }
                ClassSearchIndex.Entry entry = index.find(id, type);
                if (entry == null && !ownerMatches && !index.hasCapacity()) {
                    partial = true;
                    continue;
                }
                long revision = source.revision(type);
                if (entry == null || entry.revision != revision) {
                    if (reads >= BYTECODE_CLASS_LIMIT || bytes >= BYTE_BUDGET) {
                        partial = true;
                        continue;
                    }
                    reads++;
                    byte[] code = source.bytes(type);
                    if (code != null && code.length > ClassSearchIndex.MAX_CLASS_BYTES) code = null;
                    if (code != null && bytes + code.length > BYTE_BUDGET) {
                        partial = true;
                        continue;
                    }
                    if (code != null) bytes += code.length;
                    entry = index.update(id, type, revision, code, entry);
                }
                if (source.revision(type) != revision) {
                    partial = true;
                    continue;
                }
                inspected++;
                if (!entry.content.available) unavailable++;
                if (entry.content.partial) partial = true;
                for (ClassSearchIndex.Symbol symbol : entry.content.symbols) {
                    if (System.nanoTime() >= deadline) {
                        partial = true;
                        break;
                    }
                    if ((!symbolsOnly || !"STRINGS".equals(symbol.kind)) && matchesNormalized(symbol.searchable))
                        hit(symbol.kind, id, owner, symbol.member, symbol.descriptor, loader, symbol.value);
                }
            }
            StringBuilder out = new StringBuilder("S\t1\t").append(catalog.length).append('\t').append(reads)
                    .append('\t').append(unavailable).append('\t').append(bytes).append('\t')
                    .append(loaded.length > catalog.length).append('\t').append(partial || unavailable > 0).append('\n');
            for (Map.Entry<String, Integer> entry : counts.entrySet())
                out.append("C\t").append(entry.getKey())
                        .append('\t').append(entry.getValue()).append('\t')
                        .append(entry.getValue() > RESULT_LIMIT || truncated.contains(entry.getKey())).append('\n');
            return out.append(rows).toString();
        }

        private boolean matches(String text) {
            return matchesNormalized(text.toLowerCase(Locale.ROOT));
        }

        private boolean matchesNormalized(String value) {
            for (String term : terms) if (!value.contains(term)) return false;
            return true;
        }

        private void hit(String kind, String id, String owner, String member, String descriptor, String loader, String value) {
            int count = counts.get(kind);
            if (count >= RESULT_LIMIT) {
                counts.put(kind, count + 1);
                return;
            }
            String bounded = value.length() > 4096 ? value.substring(0, 4093) + "..." : value;
            String key = kind + '\0' + id + '\0' + member + '\0' + descriptor + '\0' + bounded;
            if (!seen.add(key)) return;
            counts.put(kind, count + 1);
            String row = "R\t" + kind + '\t' + encoded(id) + '\t' + encoded(owner) + '\t' + encoded(member)
                    + '\t' + encoded(descriptor) + '\t' + encoded(loader) + '\t' + encoded(bounded) + '\n';
            if (rows.length() + row.length() <= MAX_RESPONSE_CHARS) rows.append(row);
            else truncated.add(kind);
        }

    }

    private static final class Candidate {
        final Class<?> type;
        final boolean matches;

        Candidate(Class<?> type, boolean matches) {
            this.type = type;
            this.matches = matches;
        }
    }

    private static String encoded(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
