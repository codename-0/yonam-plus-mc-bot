package com.yonambot;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.geysermc.mcprotocollib.network.ClientSession;
import org.geysermc.mcprotocollib.network.Session;
import org.geysermc.mcprotocollib.network.event.session.DisconnectedEvent;
import org.geysermc.mcprotocollib.network.event.session.SessionAdapter;
import org.geysermc.mcprotocollib.network.factory.ClientNetworkSessionFactory;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.MinecraftProtocol;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundPlayerPositionPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundSetHealthPacket;
import org.geysermc.mcprotocollib.protocol.packet.common.clientbound.ClientboundCustomPayloadPacket;
import org.geysermc.mcprotocollib.protocol.packet.common.serverbound.ServerboundCustomPayloadPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket;
import org.geysermc.mcprotocollib.protocol.packet.common.clientbound.ClientboundPingPacket;
import org.geysermc.mcprotocollib.protocol.packet.common.serverbound.ServerboundPongPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundClientCommandPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundAcceptTeleportationPacket;
import org.geysermc.mcprotocollib.protocol.data.game.ClientCommand;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Slf4j
public class Bot {
    @Getter private static Bot instance;
    @Getter private Entity entity;

    @Getter private ClientSession client;
    @Setter private boolean preventReconnect = false;

    // Fallback staging area when offline
    private final List<BotEffector> activeActions = new ArrayList<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    
    private String currentHost;
    private int currentPort;
    private final String currentUsername = "yonam";

    private Bot() {}

    public static synchronized Bot start() {
        if (instance == null) {
            log.info("Initializing Bot Singleton instance manually...");
            instance = new Bot();
            
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                log.info("[Shutdown Hook] Commencing graceful termination...");
                instance.shutdownGracefully();
            }, "Bot-Shutdown-Hook"));
        }
        return instance;
    }

    /**
     * Connects to a server using runtime-provided variables.
     */
    public synchronized void connect(String host, int port) {
        this.currentHost = host;
        this.currentPort = port;
        this.connectToServer();
    }

    public synchronized void registerAction(BotEffector action) {
        activeActions.add(action);
        if (client != null && client.isConnected()) {
            client.addListener(action);
        }
    }

    public synchronized void deregisterAction(BotEffector action) {
        activeActions.remove(action);
        if (client != null) {
            client.removeListener(action);
        }
    }

    private void connectToServer() {
        if (preventReconnect) return;
        
        // Validation safeguard
        if (currentHost == null || currentUsername == null) {
            log.error("Cannot connect: Host or Username has not been configured.");
            return;
        }

        log.info("Attempting to connect to the server {}:{} as {}...", currentHost, currentPort, currentUsername);
        
        try {
            MinecraftProtocol protocol = new MinecraftProtocol(currentUsername);
            this.client = ClientNetworkSessionFactory.factory()
                .setRemoteSocketAddress(new InetSocketAddress(currentHost, currentPort))
                .setProtocol(protocol)
                .create();

            client.addListener(new SessionAdapter() {
                @Override
                public void packetReceived(Session session, Packet packet) {
    
                    // 1. Fabric Handshake Check
                    if (packet instanceof ClientboundCustomPayloadPacket payloadPacket) {
                        String channelStr = payloadPacket.getChannel().asString();
                        log.info("[Fabric Check] Received custom payload channel: {}", channelStr);
                        if (channelStr.contains("fabric")) {
                            log.info("[Fabric Check] Acknowledging Fabric channel...");
                            session.send(new ServerboundCustomPayloadPacket(payloadPacket.getChannel(), new byte[0]));
                        }
                    }

                    // 2. Keep Alives
                    if (packet instanceof ClientboundPingPacket pingPacket) {
                        session.send(new ServerboundPongPacket(pingPacket.getId()));
                    }

                    // 3. Game State Initialization Log
                    if (packet instanceof ClientboundLoginPacket loginPacket) {
                        if(getInstance().entity == null) {
                            getInstance().entity = new Entity(loginPacket.getEntityId());
                        }
                        log.info("[Bot {}] SUCCESS! Connected and visible on the Fabric server.", getEntity().getId());
                    }

                    // 4. Track Incoming Forced Positions / Teleports
                    if (packet instanceof ClientboundPlayerPositionPacket posPacket) {
                        getInstance().entity.setPosition(posPacket.getPosition());
                        session.send(new ServerboundAcceptTeleportationPacket(posPacket.getId()));
                    }

                    handleRespawn(session, packet);
                }

                @Override
                public void disconnected(DisconnectedEvent event) {
                    log.warn("Disconnected from server. Reason: {}", event.getReason());
                    handleReconnect();
                }
            });

            synchronized (this) {
                for (BotEffector action : activeActions) {
                    client.addListener(action);
                    log.info("Successfully bound behavior module [{}] to live session pipeline.", action.getClass().getSimpleName());
                }
            }

            client.connect();

        } catch (Exception e) {
            log.error("Failed to initialize connection: {}", e.getMessage());
            handleReconnect();
        }
    }

    public synchronized void shutdownGracefully() {
        this.preventReconnect = true;
        log.info("System shutting down. Alerting all self-registered actions...");

        for (BotEffector action : new ArrayList<>(activeActions)) {
            action.cleanup();
        }
        activeActions.clear();

        scheduler.shutdown();
        if (client != null && client.isConnected()) {
            client.disconnect("Bot process shutting down cleanly.");
        }
    }

    private void handleReconnect() {
        if (preventReconnect) return;
        log.info("Waiting 5 seconds before reconnecting to {}:{}...", currentHost, currentPort);
        scheduler.schedule(this::connectToServer, 5, TimeUnit.SECONDS);
    }

    private void handleRespawn(Session session, Packet packet) {
        boolean shouldRespawn = false;
        String deathReason = "Unknown";

        if (packet instanceof ClientboundSetHealthPacket healthPacket) {
            if (healthPacket.getHealth() <= 0.0f) {
                shouldRespawn = true;
                deathReason = "Zero HP condition detected (" + healthPacket.getHealth() + " HP)";
            }
        }

        if (shouldRespawn && session instanceof ClientSession clientSession) {
            log.warn("[Respawn Handler] Triggered! Reason: {}", deathReason);
            
            scheduler.schedule(() -> {
                if (clientSession.isConnected()) {
                    log.info("[Respawn Handler] Dispatching ServerboundClientCommandPacket (PERFORM_RESPAWN)...");
                    clientSession.send(new ServerboundClientCommandPacket(ClientCommand.PERFORM_RESPAWN));
                }
            }, 200, TimeUnit.MILLISECONDS);
        }
    }
}