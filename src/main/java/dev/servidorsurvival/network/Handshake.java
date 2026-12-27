package dev.servidorsurvival.network;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

/** Barra, antes de entrar no mundo, quem está sem o mod ou com outra versão do contrato. */
public final class Handshake {
	private static final ConfigurationTask.Type TASK_TYPE = new ConfigurationTask.Type(HelloPayload.TYPE.id().toString());

	private Handshake() {
	}

	public static void register() {
		ServerConfigurationConnectionEvents.CONFIGURE.register((listener, server) -> start(listener));
		ServerConfigurationNetworking.registerGlobalReceiver(HelloReplyPayload.TYPE,
				(payload, context) -> finish(payload, context.packetListener()));
	}

	private static void start(ServerConfigurationPacketListenerImpl listener) {
		if (ServerConfigurationNetworking.canSend(listener, HelloPayload.TYPE)) {
			listener.addTask(new HelloTask());
		} else {
			listener.disconnect(Component.literal("Instale o modpack do servidor para entrar."));
		}
	}

	private static void finish(HelloReplyPayload reply, ServerConfigurationPacketListenerImpl listener) {
		if (reply.protocolVersion() == ModPayloads.PROTOCOL_VERSION) {
			listener.completeTask(TASK_TYPE);
		} else {
			listener.disconnect(Component.literal("Modpack em versão diferente da do servidor (cliente %d, servidor %d). Atualize para entrar."
					.formatted(reply.protocolVersion(), ModPayloads.PROTOCOL_VERSION)));
		}
	}

	private record HelloTask() implements ConfigurationTask {
		@Override
		public void start(Consumer<Packet<?>> sender) {
			sender.accept(ServerConfigurationNetworking.createClientboundPacket(new HelloPayload(ModPayloads.PROTOCOL_VERSION)));
		}

		@Override
		public Type type() {
			return TASK_TYPE;
		}
	}
}
