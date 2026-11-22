import java.util.concurrent.Executors;

public class CarrierHop {
    public static void main(String[] args) {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 8; i++) {
                executor.submit(() -> {
                    for (int step = 0; step < 5; step++) {
                        System.out.println(Thread.currentThread());
                        try { Thread.sleep(50); }
                        catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
                    }
                });
            }
        }
    }
}
