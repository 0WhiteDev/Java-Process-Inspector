package dev.whitedev.jpi.analysis.async;

import dev.whitedev.jpi.ui.timeline.TimelineEvent;
import dev.whitedev.jpi.ui.timeline.TimelineSource;

import java.util.ArrayList;
import java.util.List;

public record AsyncExecutionEvent(long taskId, Phase phase, long timestamp, long submittingThreadId,
                                  long threadId, long parentCallId, long callId, long parentTaskId, String site) {
    public enum Phase {
        SUBMIT, START, END, CALL
    }

    public TimelineEvent timeline() {
        long parentCall = phase == Phase.SUBMIT ? parentCallId : 0;
        long workerCall = phase == Phase.CALL ? callId : 0;
        return new TimelineEvent("async:" + taskId + ":" + phase + ":" + workerCall, timestamp, TimelineSource.ASYNC,
                Long.toString(threadId), id(workerCall), id(parentCall), "Task #" + taskId + " " + phase,
                "Submitting thread #" + submittingThreadId + "\nEvent thread #" + threadId + "\n" + site,
                id(parentTaskId), phase.name(), Long.toString(taskId));
    }

    private static String id(long value) {
        return value <= 0 ? "" : Long.toString(value);
    }

    public record Batch(boolean active, int submitted, long dropped, String warning, List<AsyncExecutionEvent> events) {
        public static Batch parse(String raw) {
            if (raw.length() > 5 * 1024 * 1024) throw new IllegalArgumentException("Async event response is too large");
            boolean active = false;
            int submitted = 0;
            long dropped = 0;
            String warning = "";
            List<AsyncExecutionEvent> events = new ArrayList<>();
            for (String line : raw.split("\n")) {
                if (line.isEmpty()) continue;
                String[] fields = line.split("\t", 9);
                if ("S".equals(fields[0]) && fields.length == 4) {
                    active = "1".equals(fields[1]);
                    submitted = Integer.parseInt(fields[2]);
                    dropped = Long.parseLong(fields[3]);
                } else if ("W".equals(fields[0]) && fields.length == 2) {
                    warning = fields[1];
                } else if (fields.length == 9 && events.size() < 6000) {
                    events.add(new AsyncExecutionEvent(Long.parseLong(fields[0]), Phase.valueOf(fields[1]),
                            Long.parseLong(fields[2]), Long.parseLong(fields[3]), Long.parseLong(fields[4]),
                            Long.parseLong(fields[5]), Long.parseLong(fields[6]), Long.parseLong(fields[7]), fields[8]));
                } else {
                    throw new IllegalArgumentException("Invalid async event response");
                }
            }
            return new Batch(active, submitted, dropped, warning, List.copyOf(events));
        }
    }
}
