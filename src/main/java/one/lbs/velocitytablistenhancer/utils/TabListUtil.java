package one.lbs.velocitytablistenhancer.utils;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.player.TabList;
import com.velocitypowered.api.proxy.player.TabListEntry;
import net.kyori.adventure.text.Component;
import one.lbs.velocitytablistenhancer.VelocityTabListEnhancer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Objects;
import java.util.UUID;

public class TabListUtil {
    /**
     * Velocity's tab list implementation is not safe for concurrent modification. Event handlers
     * and the scheduled task run on different threads, so serialize all of our updates.
     */
    private static final Object UPDATE_LOCK = new Object();

    public static TabListEntry getTabListEntry(TabList tabList, Player viewer, Player player) {
        return TabListEntry.builder()
                .tabList(tabList)
                .profile(player.getGameProfile())
                .displayName(getDesiredDisplayName(viewer, player))
                .latency(toTabListLatency(player.getPing()))
                .gameMode(0)
                .build();
    }

    public static Component getServerDisplayName(Player player, ServerConnection currentServer) {
        return TextUtil.getUsernameComponentWithoutEvent(player.getGameProfile().getName())
                .append(Component.text(" ["))
                .append(TextUtil.getServerNameComponent(currentServer.getServerInfo().getName()))
                .append(Component.text(']'));
    }

    public static Component getRegularDisplayName(Player player) {
        return Component.text(player.getGameProfile().getName());
    }

    private static Component getDesiredDisplayName(Player viewer, Player player) {
        if (inSameServer(viewer, player)) {
            return getRegularDisplayName(player);
        }
        // While a player is switching servers there is no server name to display yet.
        return player.getCurrentServer()
                .map(serverConnection -> getServerDisplayName(player, serverConnection))
                .orElse(null);
    }

    private static int toTabListLatency(long ping) {
        if (ping < 0 || ping > Integer.MAX_VALUE) {
            return -1;
        }
        return (int) ping;
    }

    public static void updateTabListEntry(TabListEntry tabListEntry, Player player, Player itemPlayer) {
        Component component = getDesiredDisplayName(player, itemPlayer);
        if (component != null && !Objects.equals(tabListEntry.getDisplayNameComponent().orElse(null), component)) {
            tabListEntry.setDisplayName(component);
        }

        int latency = toTabListLatency(itemPlayer.getPing());
        if (tabListEntry.getLatency() != latency && latency != -1) {
            tabListEntry.setLatency(latency);
        }

        if (!inSameServer(player, itemPlayer) && tabListEntry.getGameMode() != 0) {
            tabListEntry.setGameMode(0);
        }
    }

    private static boolean inSameServer(Player player1, Player player2) {
        if (player1.getCurrentServer().isEmpty() || player2.getCurrentServer().isEmpty()) {
            return false;
        }
        String server1 = player1.getCurrentServer().get().getServerInfo().getName();
        String server2 = player2.getCurrentServer().get().getServerInfo().getName();
        return server1.equals(server2);
    }

    /**
     * Brings every online player's tab list in sync with the proxy's player list.
     *
     * <p>This uses only the public {@link TabList} API. Calling a setter on a
     * {@link TabListEntry} sends the update to the client immediately.</p>
     */
    public static void updateTabList(VelocityTabListEnhancer instance) {
        synchronized (UPDATE_LOCK) {
            Collection<Player> players = new ArrayList<>(instance.server.getAllPlayers());
            for (Player toPlayer : players) {
                // Do not send play-state packets to a player who is still logging in or switching
                // to a backend server.
                if (toPlayer.getCurrentServer().isEmpty()) {
                    continue;
                }

                TabList tabList = toPlayer.getTabList();
                for (Player entryPlayer : players) {
                    // Keep the local player's entry owned by the backend server.
                    if (toPlayer.getUniqueId().equals(entryPlayer.getUniqueId())) {
                        continue;
                    }
                    if (getDesiredDisplayName(toPlayer, entryPlayer) == null) {
                        // The entry player is currently between servers.
                        continue;
                    }

                    TabListEntry entry = tabList.getEntry(entryPlayer.getUniqueId()).orElse(null);
                    if (entry == null) {
                        tabList.addEntry(getTabListEntry(tabList, toPlayer, entryPlayer));
                    } else {
                        updateTabListEntry(entry, toPlayer, entryPlayer);
                    }
                }
            }
        }
    }

    /**
     * Removes a player who has left the proxy from every remaining player's tab list.
     */
    public static void removePlayerFromTabLists(VelocityTabListEnhancer instance, UUID uniqueId) {
        synchronized (UPDATE_LOCK) {
            // A conflicting login can unregister the old connection while a new connection with
            // the same UUID is already online. In that case the tab list entry must be kept.
            if (instance.server.getPlayer(uniqueId).isPresent()) {
                return;
            }
            for (Player viewer : instance.server.getAllPlayers()) {
                if (viewer.getUniqueId().equals(uniqueId) || viewer.getCurrentServer().isEmpty()) {
                    continue;
                }
                TabList tabList = viewer.getTabList();
                if (tabList.containsEntry(uniqueId)) {
                    tabList.removeEntry(uniqueId);
                }
            }
        }
    }
}
