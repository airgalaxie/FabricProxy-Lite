package one.oktw;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import one.oktw.mixin.core.ConnectionAccessor;
import one.oktw.mixin.core.ServerLoginPacketListenerAccessor;
import org.apache.logging.log4j.LogManager;

import java.net.InetSocketAddress;

class PacketHandler {
    private final ModConfig config;

    PacketHandler(ModConfig config) {
        this.config = config;
    }

    void handleVelocityPacket(MinecraftServer server, ServerLoginPacketListenerImpl handler, boolean understood, FriendlyByteBuf buf, ServerLoginNetworking.LoginSynchronizer synchronizer, PacketSender ignored) {
        if (!understood) {
            handler.disconnect(Component.nullToEmpty(config.getAbortedMessage()));
            return;
        }

        synchronizer.waitFor(server.submit(() -> {
            try {
                if (!VelocityLib.checkIntegrity(buf)) {
                    handler.disconnect(Component.nullToEmpty("Unable to verify player details"));
                    return;
                }
                VelocityLib.checkVersion(buf);
            } catch (RuntimeException e) {
                LogManager.getLogger().error("Secret check failed.", e);
                handler.disconnect(Component.nullToEmpty("Unable to verify player details"));
                return;
            }

            ServerLoginPacketListenerAccessor login = (ServerLoginPacketListenerAccessor) handler;
            Connection connection = login.getConnection();
            InetSocketAddress forwardedAddress;
            GameProfile profile;
            try {
                if (!(connection.getRemoteAddress() instanceof InetSocketAddress remoteAddress)) {
                    throw new IllegalStateException("Velocity forwarding requires an IP connection.");
                }
                forwardedAddress = new InetSocketAddress(VelocityLib.readAddress(buf), remoteAddress.getPort());
                profile = VelocityLib.createProfile(buf);
            } catch (RuntimeException e) {
                LogManager.getLogger().warn("Unable to read the forwarded player address or profile.", e);
                handler.disconnect(Component.nullToEmpty("Unable to read player profile"));
                return;
            }

            ((ConnectionAccessor) connection).setAddress(forwardedAddress);
            if (config.getHackEarlySend()) {
                login.setResolvedUserProfile(profile);
                handler.handleHello(new ServerboundHelloPacket(profile.name(), profile.id()));
            }

            login.setResolvedUserProfile(profile);
        }));
    }
}
