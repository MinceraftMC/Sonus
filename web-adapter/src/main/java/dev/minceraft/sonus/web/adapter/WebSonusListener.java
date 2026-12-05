package dev.minceraft.sonus.web.adapter;

import dev.minceraft.sonus.common.data.ISonusPlayer;
import dev.minceraft.sonus.common.data.SonusPlayerState;
import dev.minceraft.sonus.common.rooms.IRoom;
import dev.minceraft.sonus.common.service.ISonusServiceEvents;
import dev.minceraft.sonus.web.adapter.connection.WebSocketConnection;
import dev.minceraft.sonus.web.protocol.model.SonusWebPlayerState;
import dev.minceraft.sonus.web.protocol.model.SonusWebRoom;
import dev.minceraft.sonus.web.protocol.packets.clientbound.RoomAddPacket;
import dev.minceraft.sonus.web.protocol.packets.clientbound.RoomRemovePacket;
import dev.minceraft.sonus.web.protocol.packets.clientbound.StateRemovePacket;
import dev.minceraft.sonus.web.protocol.packets.clientbound.StateUpdatePacket;
import net.kyori.adventure.text.Component;
import org.jspecify.annotations.NullMarked;

import java.util.UUID;

@NullMarked
public class WebSonusListener implements ISonusServiceEvents {

    private final WebAdapter adapter;

    public WebSonusListener(WebAdapter adapter) {
        this.adapter = adapter;
    }

    @Override
    public void onPlayerSwitchBackend(UUID playerId) {
        ISonusPlayer player = this.adapter.getService().getPlayerManager().getPlayer(playerId);
        if (player == null) {
            return;
        }
        player.clearStates(); // discard old states

        WebSessionManager sessions = this.adapter.getSessions();
        WebSocketConnection connection = sessions.getConnection(playerId);
        if (connection != null) {
            // resync
            player.handleConnect();
            connection.sendConnected();
            sessions.sendPlayerStates(connection);
        }

        sessions.removeUnreceivableState(player);
    }

    @Override
    public void onPlayerDisconnect(ISonusPlayer player) {
        WebSessionManager sessions = this.adapter.getSessions();
        sessions.removeSession(player.getUniqueId());
        sessions.broadcastRemoval(connection ->
                new StateRemovePacket(player.getUniqueId(connection.getPlayer())));
    }

    @Override
    public void onPlayerStateUpdate(ISonusPlayer player, boolean globalUpdate) {
        WebSessionManager sessions = this.adapter.getSessions();
        if (!player.isConnected() || (!player.isVoiceActive() && player.getPrimaryRoom() == null)) {
            sessions.broadcastRemoval(connection ->
                    new StateRemovePacket(player.getUniqueId(connection.getPlayer())));
            return;
        }

        sessions.broadcastFrom(player, !globalUpdate, connection ->
                new StateUpdatePacket(SonusWebPlayerState.fromState(player, connection.getPlayer())));
    }

    @Override
    public void onPlayerNickUpdate(ISonusPlayer player, UUID previousNick) {
        this.adapter.getSessions().broadcastRemoval(__ ->
                new StateRemovePacket(previousNick));

        this.onPlayerStateUpdate(player, true);
    }

    @Override
    public void onPrimaryRoomJoined(ISonusPlayer player, IRoom room) {
        WebSocketConnection connection = this.adapter.getSessions().getConnection(player.getUniqueId());
        if (connection == null) {
            return;
        }

        // send states of all pre-existing members to the joining player; this is needed
        // for members on other backends, which the joining player never received a state for
        for (ISonusPlayer member : room.getMembers()) {
            if (member == player || !member.isVoiceActive() || !player.canReceive(member)) {
                continue;
            }
            connection.sendPacket(new StateUpdatePacket(SonusWebPlayerState.fromState(member, player)));
        }
    }

    @Override
    public void onGroupCreate(IRoom room) {
        this.adapter.getSessions().broadcast(connection ->
                new RoomAddPacket(SonusWebRoom.fromRoom(room, connection.getPlayer())));
    }

    @Override
    public void onGroupRemove(IRoom room) {
        this.adapter.getSessions().broadcast(new RoomRemovePacket(room.getId()));
    }

    @Override
    public void onConnectionState(ISonusPlayer player) {
        if (this.adapter.getSessions().getConnection(player.getUniqueId()) != null) {
            this.sendConnectionStateMessage(player, player.isVoiceActive());
        }
    }

    @Override
    public void onPlayerVisibilityStateUpdate(ISonusPlayer player, ISonusPlayer target, SonusPlayerState state) {
        WebSocketConnection connection = this.adapter.getSessions().getConnection(player.getUniqueId());
        if (connection == null) {
            return;
        }
        if (state.isFullyHidden()) {
            StateRemovePacket packet = new StateRemovePacket();
            packet.setPlayerId(target.getUniqueId(player));
            connection.sendPacket(packet);
        } else if (player.canReceive(target)) {
            StateUpdatePacket packet = new StateUpdatePacket();
            packet.setState(SonusWebPlayerState.fromState(target, player));
            connection.sendPacket(packet);
        }
    }

    public void sendConnectionStateMessage(ISonusPlayer player, boolean connected) {
        player.sendMessage(Component.translatable(connected
                ? "sonus.web.connection.active"
                : "sonus.web.connection.inactive"));
    }
}
