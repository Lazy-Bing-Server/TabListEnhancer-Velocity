package one.lbs.velocitytablistenhancer;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.proxy.Player;
import one.lbs.velocitytablistenhancer.utils.TabListUtil;

import java.util.concurrent.TimeUnit;

@Singleton
public class TabListSyncHandler {
    @Inject
    public VelocityTabListEnhancer pluginInstance;

    public static void init(VelocityTabListEnhancer pluginInstance) {
        TabListSyncHandler handler = pluginInstance.injector.getInstance(TabListSyncHandler.class);
        pluginInstance.server.getEventManager().register(pluginInstance, handler);
        // Changes to the player list are pushed immediately by the event handlers below.
        // Keep the periodic task for latency refreshes and as a safety net.
        pluginInstance.server.getScheduler().buildTask(pluginInstance, handler::updateTabList)
                .repeat(pluginInstance.config.getTabListUpdateInterval(), TimeUnit.MILLISECONDS).schedule();
    }

    public void updateTabList() {
        TabListUtil.updateTabList(pluginInstance);
    }

    @Subscribe
    public void onServerPostConnect(ServerPostConnectEvent event) {
        // Velocity clears the tab list when switching servers, so rebuild it as soon as the
        // player has finished connecting. This also publishes the player's new server to others.
        TabListUtil.updateTabList(pluginInstance);
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent disconnectEvent) {
        Player targetPlayer = disconnectEvent.getPlayer();
        TabListUtil.removePlayerFromTabLists(pluginInstance, targetPlayer.getUniqueId());
    }
}
