package com.yonambot;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.cloudburstmc.math.vector.Vector3d;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerPosRotPacket;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Slf4j
public class PhysicsCore extends BotEffector {
    @Getter private static PhysicsCore instance = new PhysicsCore();
    private final ScheduledExecutorService physicsExecutor;
    private final int PHYSICS_INTERVAL_MS = 50;

    private final double GRAVITY = 0.08;
    private final double DRAG_VERTICAL = 0.98;
    private final double DRAG_HORIZONTAL = 0.91;

    @Getter private boolean horizontalCollision = false;

    // Local physics tracking values
    private Vector3d physicsPos = Vector3d.from(0.0, 0.0, 0.0);
    private Vector3d physicsVel = Vector3d.from(0.0, 0.0, 0.0);
    private boolean physicsOnGround = true;

    // Structural states to auto-detect server teleports cleanly
    private Vector3d serverBaselinePos = null;
    private Vector3d lastSentAbsolutePos = null;

    private Vector3d pendingForces = Vector3d.from(0.0, 0.0, 0.0);

    public PhysicsCore() {
        super();
        this.physicsExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "Bot-Physics-Core");
            thread.setDaemon(true);
            return thread;
        });
        
        this.physicsExecutor.scheduleAtFixedRate(this::tickEnvironment, 0, PHYSICS_INTERVAL_MS, TimeUnit.MILLISECONDS);
        log.info("PhysicsCore online. Monitoring entity state for independent synchronization.");
    }

    public synchronized void applyForce(Vector3d force) {
        this.pendingForces = this.pendingForces.add(force);
    }

    private void tickEnvironment() {
        Bot bot = Bot.getInstance();
        if (bot == null || bot.getClient() == null || !bot.getClient().isConnected() || bot.getEntity() == null) {
            return;
        }

        Entity entity = bot.getEntity();
        
        synchronized (entity) {
            Vector3d currentEntityPos = entity.getPosition();

            // 1. AUTO-SYNC DETECTOR: If someone else (like the server position packet) 
            // changed the entity position under our feet, re-baseline immediately.
            if (lastSentAbsolutePos != null && !currentEntityPos.equals(lastSentAbsolutePos)) {
                log.info("[Physics Core] Server teleport or correction detected. Resetting sandbox tracking baselines.");
                this.serverBaselinePos = currentEntityPos;
                this.physicsPos = Vector3d.from(0.0, 0.0, 0.0);
                this.physicsVel = Vector3d.from(0.0, 0.0, 0.0);
                this.physicsOnGround = true;
            }

            // 2. Initialize baseline on first spawn
            if (this.serverBaselinePos == null) {
                this.serverBaselinePos = currentEntityPos;
            }

            // 3. Process Sandbox Forces Frame
            Vector3d activeForces;
            synchronized (this) {
                activeForces = this.pendingForces;
                this.pendingForces = Vector3d.from(0.0, 0.0, 0.0);
            }

            double baseNewXVel = this.physicsVel.getX() + activeForces.getX();
            double baseNewYVel = this.physicsVel.getY() + activeForces.getY();
            double baseNewZVel = this.physicsVel.getZ() + activeForces.getZ();

            double nextYVel = (baseNewYVel - GRAVITY) * DRAG_VERTICAL;
            double nextXVel = baseNewXVel * DRAG_HORIZONTAL;
            double nextZVel = baseNewZVel * DRAG_HORIZONTAL;

            if (Math.abs(nextXVel) < 0.003) nextXVel = 0;
            if (Math.abs(nextZVel) < 0.003) nextZVel = 0;

            this.physicsVel = Vector3d.from(nextXVel, nextYVel, nextZVel);
            this.physicsPos = this.physicsPos.add(this.physicsVel);

            // Bounding floor check relative to baseline height floor (Y=0 offset)
            if (this.physicsPos.getY() <= 0.0) {
                this.physicsPos = Vector3d.from(this.physicsPos.getX(), 0.0, this.physicsPos.getZ());
                this.physicsVel = Vector3d.from(this.physicsVel.getX(), 0.0, this.physicsVel.getZ());
                this.physicsOnGround = true;
            } else {
                this.physicsOnGround = false;
            }

            // 4. Synthesize absolute values and update entity state securely
            Vector3d combinedPos = this.serverBaselinePos.add(this.physicsPos);
            
            entity.setOnGround(this.physicsOnGround);
            entity.setPosition(combinedPos); // Store our local calculation choice 

            // Save this tick's final vector position so we can compare against it next frame
            this.lastSentAbsolutePos = combinedPos;

            // 5. Fire Outbound Movement Network Packets
            bot.getClient().send(new ServerboundMovePlayerPosRotPacket(
                    this.physicsOnGround,
                    this.horizontalCollision,
                    combinedPos.getX(),
                    combinedPos.getY(),
                    combinedPos.getZ(),
                    entity.getYRot(),
                    entity.getXRot()
            ));

            log.info("Sent position: ({}; {}; {}) | OnGround: {}", 
                    combinedPos.getX(), combinedPos.getY(), combinedPos.getZ(), this.physicsOnGround);
        }
    }

    @Override 
    public void cleanup() { 
        physicsExecutor.shutdownNow(); 
    }
}