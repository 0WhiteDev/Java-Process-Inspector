package dev.whitedev.jpi.ui.timeline;

public enum TimelineSource {
    TRACE("Trace"),
    API_HOOK("API hook"),
    NETWORK("Network"),
    CLASS_LOAD("Class load"),
    FIELD("Static field"),
    FIELD_WRITE("Field write"),
    CFG("CFG branch"),
    SNAPSHOT("Snapshot"),
    DEBUG("Debugger"),
    FILE("File I/O"),
    PROFILER("JFR profiler"),
    THREAD("Thread analyzer"),
    VALUE_TRACE("Value trace"),
    MARKER("Marker"),
    ASYNC("Async handoff");

    private final String label;

    TimelineSource(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
