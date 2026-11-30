package dev.whitedev.jpi.agent.search;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.lang.ref.WeakReference;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class ClassSearchIndex {
    static final int MAX_CLASS_BYTES = 4 * 1024 * 1024;
    private static final int MAX_ENTRIES = 5000;
    private static final long MAX_WEIGHT = 64L * 1024 * 1024;
    private static final int MAX_CLASS_WEIGHT = 2 * 1024 * 1024;
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>(128, 0.75f, true);
    private long weight;
    private boolean saturated;

    void retain(Set<Class<?>> loaded) {
        Iterator<Entry> iterator = entries.values().iterator();
        while (iterator.hasNext()) {
            Entry entry = iterator.next();
            if (!loaded.contains(entry.type.get())) {
                iterator.remove();
                weight -= entry.content.weight;
                saturated = false;
            }
        }
    }

    boolean hasCapacity() {
        return entries.size() < MAX_ENTRIES && !saturated;
    }

    Entry find(String id, Class<?> type) {
        Entry entry = entries.get(id);
        return entry == null || entry.type.get() != type ? null : entry;
    }

    Entry update(String id, Class<?> type, long revision, byte[] bytes, Entry previous) {
        byte[] hash = digest(bytes);
        Content content = previous != null && Arrays.equals(previous.hash, hash)
                ? previous.content : parse(type.getName(), bytes);
        Entry entry = new Entry(type, revision, hash, content);
        Entry replaced = entries.put(id, entry);
        if (replaced != null) weight -= replaced.content.weight;
        weight += content.weight;
        while (entries.size() > MAX_ENTRIES || weight > MAX_WEIGHT) {
            saturated = true;
            Iterator<Entry> iterator = entries.values().iterator();
            weight -= iterator.next().content.weight;
            iterator.remove();
        }
        return entry;
    }

    private static byte[] digest(byte[] bytes) {
        if (bytes == null) return null;
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private static Content parse(final String owner, byte[] bytes) {
        final Content content = new Content();
        if (bytes == null) {
            content.available = false;
            return content;
        }
        try {
            new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
                    content.add("FIELDS", name, descriptor, name, owner + "." + name + " " + descriptor);
                    return null;
                }

                @Override
                public MethodVisitor visitMethod(int access, final String name, final String descriptor,
                                                 String signature, String[] exceptions) {
                    content.add("METHODS", name, descriptor, name, owner + "." + name + " " + descriptor);
                    if (content.partial) return null;
                    return new MethodVisitor(Opcodes.ASM9) {
                        private final Set<String> constants = new HashSet<>();

                        @Override
                        public void visitLdcInsn(Object value) {
                            if (!content.partial && value instanceof String && constants.add((String) value))
                                content.add("STRINGS", name, descriptor, (String) value, (String) value);
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return content;
        } catch (RuntimeException error) {
            Content unavailable = new Content();
            unavailable.available = false;
            return unavailable;
        }
    }

    static final class Entry {
        private final WeakReference<Class<?>> type;
        final long revision;
        private final byte[] hash;
        final Content content;

        Entry(Class<?> type, long revision, byte[] hash, Content content) {
            this.type = new WeakReference<>(type);
            this.revision = revision;
            this.hash = hash;
            this.content = content;
        }
    }

    static final class Content {
        final List<Symbol> symbols = new ArrayList<>();
        long weight = 256;
        boolean partial;
        boolean available = true;

        void add(String kind, String member, String descriptor, String value, String searchable) {
            if (partial) return;
            long cost = 160 + 2L * (member.length() + descriptor.length() + value.length() + searchable.length());
            if (weight + cost > MAX_CLASS_WEIGHT) {
                partial = true;
                return;
            }
            symbols.add(new Symbol(kind, member, descriptor, value, searchable.toLowerCase(Locale.ROOT)));
            weight += cost;
        }
    }

    static final class Symbol {
        final String kind;
        final String member;
        final String descriptor;
        final String value;
        final String searchable;

        Symbol(String kind, String member, String descriptor, String value, String searchable) {
            this.kind = kind;
            this.member = member;
            this.descriptor = descriptor;
            this.value = value;
            this.searchable = searchable;
        }
    }
}
