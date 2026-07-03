package com.yonambot;

import org.geysermc.mcprotocollib.network.event.session.SessionAdapter;

public abstract class BotEffector extends SessionAdapter {

    public BotEffector() {
        // Automatically find the singleton and register itself!
        if (Bot.getInstance() != null) {
            Bot.getInstance().registerAction(this);
        }
    }

    /**
     * Every action must define how it cleans up its own threads/resources.
     */
    public abstract void cleanup();

    /**
     * Clean way for the action to completely tear itself down on the fly.
     */
    public final void destroy() {
        if (Bot.getInstance() != null) {
            Bot.getInstance().deregisterAction(this);
        }
        this.cleanup();
    }
}