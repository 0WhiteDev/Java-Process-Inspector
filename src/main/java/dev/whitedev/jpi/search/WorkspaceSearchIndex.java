package dev.whitedev.jpi.search;

import dev.whitedev.jpi.deobfuscation.DeobfuscationWorkspace;
import dev.whitedev.jpi.deobfuscation.MappingEntry;
import dev.whitedev.jpi.ui.timeline.RuntimeTimelineStore;
import dev.whitedev.jpi.ui.timeline.TimelineEvent;
import dev.whitedev.jpi.ui.timeline.TimelineSource;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class WorkspaceSearchIndex {
    private static final int TEXT_LIMIT = 16_384;
    private static final int MAPPING_LIMIT = 20_000;
    private static final long TEXT_BUDGET = 4 * 1024 * 1024;
    private final DeobfuscationWorkspace workspace;
    private final RuntimeTimelineStore timeline;
    private Map<String, MappingDocument> mappings = Map.of();
    private Map<String, EventDocument> events = Map.of();
    private long mappingRevision = -1;
    private long timelineRevision = -1;
    private boolean mappingsPartial;
    private boolean eventsPartial;

    public WorkspaceSearchIndex(DeobfuscationWorkspace workspace, RuntimeTimelineStore timeline) {
        this.workspace = workspace;
        this.timeline = timeline;
    }

    public synchronized SearchReport search(String query) {
        long nextMapping = workspace.revision();
        if (mappingRevision != nextMapping) {
            updateMappings(workspace.entries());
            mappingRevision = nextMapping;
        }
        long nextTimeline = timeline.revision();
        if (timelineRevision != nextTimeline) {
            updateEvents(timeline.events());
            timelineRevision = nextTimeline;
        }
        return find(query);
    }

    private void updateMappings(List<MappingEntry> entries) {
        Map<String, MappingDocument> updated = new LinkedHashMap<>();
        long characters = 0;
        mappingsPartial = false;
        for (MappingEntry entry : entries) {
            boolean alias = !entry.mappedName().isEmpty() || !entry.tags().isEmpty() || !entry.color().isEmpty() || !entry.enabled();
            if (!alias && entry.comment().isBlank()) continue;
            MappingDocument document = mappings.get(entry.key());
            if (document == null || !document.same(entry)) document = mapping(entry, alias);
            characters += document.text().length() + document.notes().length();
            mappingsPartial |= document.partial();
            if (characters > TEXT_BUDGET || updated.size() == MAPPING_LIMIT) {
                mappingsPartial = true;
                break;
            }
            updated.put(entry.key(), document);
        }
        mappings = updated;
    }

    private void updateEvents(List<TimelineEvent> ordered) {
        Map<String, EventDocument> updated = new LinkedHashMap<>();
        long characters = 0;
        eventsPartial = false;
        for (int i = ordered.size() - 1; i >= 0; i--) {
            TimelineEvent event = ordered.get(i);
            EventDocument document = events.get(event.key());
            if (document == null || document.event() != event) {
                String text = event.summary() + " " + event.details() + " " + event.thread() + " " + event.subject() + " " + event.value();
                document = new EventDocument(event, normalized(text), text.length() > TEXT_LIMIT);
            }
            characters += document.text().length();
            eventsPartial |= document.partial();
            if (characters > TEXT_BUDGET) {
                eventsPartial = true;
                break;
            }
            updated.put(event.key(), document);
        }
        events = updated;
    }

    private SearchReport find(String query) {
        String[] terms = query.toLowerCase(Locale.ROOT).split("\\s+");
        SearchResults results = new SearchResults();
        for (MappingDocument document : mappings.values()) {
            MappingEntry entry = document.entry();
            if (document.alias() && matches(terms, document.text())) {
                results.add(new SearchHit(SearchCategory.MAPPINGS, entry.key(),
                        entry.mappedName().isEmpty() ? entry.originalName() : entry.mappedName(), entry.location(),
                        entry.location() + "\nMapped: " + entry.mappedName() + "\nTags: " + entry.tags() + "\nEnabled: " + entry.enabled(),
                        "", entry.owner(), entry.originalName(), entry.descriptor(), entry.key()));
            }
            if (!entry.comment().isBlank() && matches(terms, document.notes())) {
                results.add(new SearchHit(SearchCategory.NOTES, entry.key(), excerpt(entry.comment()), entry.location(),
                        entry.location() + "\n\n" + entry.comment(), "", entry.owner(), entry.originalName(), entry.descriptor(), entry.key()));
            }
        }
        for (EventDocument document : events.values()) {
            if (!matches(terms, document.text())) continue;
            TimelineEvent event = document.event();
            String location = Instant.ofEpochMilli(event.timestamp()) + " | " + event.source() + " | " + event.thread();
            results.add(eventHit(SearchCategory.TIMELINE, event, location));
            if (event.source() == TimelineSource.NETWORK)
                results.add(eventHit(SearchCategory.NETWORK, event, location));
        }
        if (mappingsPartial) {
            results.markPartial(SearchCategory.MAPPINGS);
            results.markPartial(SearchCategory.NOTES);
        }
        if (eventsPartial) {
            results.markPartial(SearchCategory.TIMELINE);
            results.markPartial(SearchCategory.NETWORK);
        }
        return results.report(List.of("Mappings and notes come from the current workspace. Timeline and network results include already recorded events only."));
    }

    static SearchReport search(String query, List<MappingEntry> mappings, List<TimelineEvent> events) {
        WorkspaceSearchIndex index = new WorkspaceSearchIndex(null, null);
        index.updateMappings(mappings);
        index.updateEvents(events);
        return index.find(query);
    }

    private static MappingDocument mapping(MappingEntry entry, boolean alias) {
        String identity = entry.location() + " " + entry.mappedName() + " " + entry.tags() + " " + entry.color();
        String notes = entry.comment().isBlank() ? "" : identity + " " + entry.comment();
        return new MappingDocument(entry, normalized(identity), normalized(notes), alias,
                identity.length() > TEXT_LIMIT || notes.length() > TEXT_LIMIT);
    }

    private static SearchHit eventHit(SearchCategory category, TimelineEvent event, String location) {
        return new SearchHit(category, event.key(), excerpt(event.summary()), location,
                location + "\n\n" + event.details(), "", "", "", "", event.key());
    }

    private static boolean matches(String[] terms, String text) {
        for (String term : terms) if (!text.contains(term)) return false;
        return true;
    }

    private static String normalized(String text) {
        return text.substring(0, Math.min(TEXT_LIMIT, text.length())).toLowerCase(Locale.ROOT);
    }

    private static String excerpt(String value) {
        String line = value.replace('\n', ' ').replace('\r', ' ');
        return line.length() > 200 ? line.substring(0, 200) + "..." : line;
    }

    private record EventDocument(TimelineEvent event, String text, boolean partial) {
    }

    private record MappingDocument(MappingEntry entry, String text, String notes, boolean alias, boolean partial) {
        boolean same(MappingEntry other) {
            return entry.enabled() == other.enabled() && entry.mappedName().equals(other.mappedName())
                    && entry.tags().equals(other.tags()) && entry.color().equals(other.color())
                    && entry.comment().equals(other.comment());
        }
    }
}
