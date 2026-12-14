package fixture.async;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class AsyncTarget {
    public static void main(String[] args) throws Exception {
        System.out.println(ProcessHandle.current().pid());
        try (var input = new BufferedReader(new InputStreamReader(System.in));
             ExecutorService worker = Executors.newSingleThreadExecutor()) {
            while ("run".equals(input.readLine())) {
                System.out.println(submit(worker));
            }
        }
    }

    private static String submit(ExecutorService worker) throws Exception {
        return worker.submit(() -> "done").get(5, TimeUnit.SECONDS);
    }
}
