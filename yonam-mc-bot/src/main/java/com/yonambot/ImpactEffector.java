package com.yonambot;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.cloudburstmc.math.vector.Vector3d;
import org.geysermc.mcprotocollib.network.Session;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetEntityMotionPacket;

@Slf4j
public class ImpactEffector extends BotEffector {
    @Getter private static ImpactEffector instance;

    public ImpactEffector() {
        super(); // Auto-registers into the Bot's activeActions pipeline
        log.info("ImpactEffector network link online.");
    }

    @Override
    public void packetReceived(Session session, Packet packet) {
        Bot bot = Bot.getInstance();
        if (bot == null || bot.getEntity() == null) return;

        // Intercept external motion packet
        if (packet instanceof ClientboundSetEntityMotionPacket motionPacket) {
            if (motionPacket.getEntityId() == bot.getEntity().getId()) {
                
                // Parse fixed-point values from server packet structure
                Vector3d motion = motionPacket.getMovement();
                double extX = motion.getX();
                double extY = motion.getY();
                double extZ = motion.getZ();

                log.info("[Impact Effector] Knockback packet parsed: ({}, {}, {}). Forwarding to Physics Core.", extX, extY, extZ);

                // Safely apply the force vectors straight down the math pipeline
                PhysicsCore.getInstance().applyForce(Vector3d.from(extX, extY, extZ));
            }
        }
    }

    @Override
    public void cleanup() {
        log.info("ImpactEffector shutdown clean.");
    }
}