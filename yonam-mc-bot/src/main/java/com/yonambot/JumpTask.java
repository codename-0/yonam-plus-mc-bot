package com.yonambot;

import lombok.extern.slf4j.Slf4j;
import org.cloudburstmc.math.vector.Vector3d;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Slf4j
public class JumpTask {
    private final ScheduledExecutorService executor;

    public JumpTask(int intervalMs) {
        this.executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "Bot-Jump-Task-Thread");
            thread.setDaemon(true);
            return thread;
        });

        this.executor.scheduleAtFixedRate(this::executeJump, intervalMs, intervalMs, TimeUnit.MILLISECONDS);
    }

    private void executeJump() {
        Bot bot = Bot.getInstance();
        if (bot == null || bot.getClient() == null || !bot.getClient().isConnected() || bot.getEntity() == null) {
            return;
        }

        Entity entity = bot.getEntity();
        synchronized (entity) {
            // The gatekeeping check lives here now!
            // We only fire the vertical force impulse if the entity state confirms we are on solid ground.
            if (entity.isOnGround()) {
                log.info("[Jump Task] On ground confirmed. Injecting vertical impulse force (+0.42).");
                PhysicsCore.getInstance().applyForce(Vector3d.from(0.0, 0.42, 0.0));
            } else {
                log.info("[Jump Task] Jump skipped: Bot is currently airborne.");
            }
        }
    }

    public void stop() {
        executor.shutdownNow();
    }
}