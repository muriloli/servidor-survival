package dev.servidorsurvival.network;

import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/** O que a tela mostra durante uma masmorra. Tudo só para exibição; a única resposta do cliente é {@link Answer}. */
public final class DungeonPayloads {
	private DungeonPayloads() {
	}

	/**
	 * Cores e clima da masmorra; negativo mantém a cor normal. {@code sky} negativo é masmorra fechada e {@code ambient} é a
	 * claridade mínima, de 0 a 10.
	 */
	public record Look(int fog, int sky, int grass, int leaves, int water, int ambient, boolean dim, boolean flooded, boolean vast) {
		static final StreamCodec<ByteBuf, Look> CODEC = StreamCodec.composite(
				ByteBufCodecs.INT, Look::fog,
				ByteBufCodecs.INT, Look::sky,
				ByteBufCodecs.INT, Look::grass,
				ByteBufCodecs.INT, Look::leaves,
				ByteBufCodecs.INT, Look::water,
				ByteBufCodecs.VAR_INT, Look::ambient,
				ByteBufCodecs.BOOL, Look::dim,
				ByteBufCodecs.BOOL, Look::flooded,
				ByteBufCodecs.BOOL, Look::vast,
				Look::new);
	}

	/** Entrou na masmorra. {@code rules} são os nomes das regras extras. */
	public record Enter(String name, String rarity, int color, int level, int floor, List<String> rules, Look look) implements CustomPacketPayload {
		public static final Type<Enter> TYPE = Codecs.type("dungeon_enter");
		public static final StreamCodec<RegistryFriendlyByteBuf, Enter> CODEC = StreamCodec.composite(
				Codecs.SHORT_TEXT, Enter::name,
				Codecs.SHORT_TEXT, Enter::rarity,
				ByteBufCodecs.INT, Enter::color,
				ByteBufCodecs.VAR_INT, Enter::level,
				ByteBufCodecs.VAR_INT, Enter::floor,
				Codecs.SHORT_TEXT.apply(ByteBufCodecs.list(16)), Enter::rules,
				Look.CODEC, Enter::look,
				Enter::new);

		@Override
		public Type<Enter> type() {
			return TYPE;
		}
	}

	/** Saiu da masmorra. {@code medal} vazio quando não houve vitória ou passou do tempo. */
	public record Leave(boolean won, String medal, int seconds, int kills, int falls, long money, List<ItemStack> loot) implements CustomPacketPayload {
		public static final Type<Leave> TYPE = Codecs.type("dungeon_leave");
		public static final StreamCodec<RegistryFriendlyByteBuf, Leave> CODEC = StreamCodec.composite(
				ByteBufCodecs.BOOL, Leave::won,
				Codecs.SHORT_TEXT, Leave::medal,
				ByteBufCodecs.VAR_INT, Leave::seconds,
				ByteBufCodecs.VAR_INT, Leave::kills,
				ByteBufCodecs.VAR_INT, Leave::falls,
				ByteBufCodecs.VAR_LONG, Leave::money,
				ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list(256)), Leave::loot,
				Leave::new);

		@Override
		public Type<Leave> type() {
			return TYPE;
		}
	}

	/** {@code value} negativo é sem barra, {@code count} negativo é sem número e {@code angle} menor que -100 é sem seta. */
	public record Meter(Component label, float value, int count, float angle, boolean danger) {
		static final StreamCodec<RegistryFriendlyByteBuf, Meter> CODEC = StreamCodec.composite(
				ComponentSerialization.STREAM_CODEC, Meter::label,
				ByteBufCodecs.FLOAT, Meter::value,
				ByteBufCodecs.INT, Meter::count,
				ByteBufCodecs.FLOAT, Meter::angle,
				ByteBufCodecs.BOOL, Meter::danger,
				Meter::new);
	}

	/** Bolsa do jogador e do grupo. {@code seconds} é o tempo já gasto. */
	public record Pouch(int coins, int flasks, int souls, List<String> keys, boolean bossKey, int seals, int sealsNeeded, int seconds, int limit) {
		static final StreamCodec<ByteBuf, Pouch> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Pouch::coins,
				ByteBufCodecs.VAR_INT, Pouch::flasks,
				ByteBufCodecs.VAR_INT, Pouch::souls,
				Codecs.SHORT_TEXT.apply(ByteBufCodecs.list(8)), Pouch::keys,
				ByteBufCodecs.BOOL, Pouch::bossKey,
				ByteBufCodecs.VAR_INT, Pouch::seals,
				ByteBufCodecs.VAR_INT, Pouch::sealsNeeded,
				ByteBufCodecs.VAR_INT, Pouch::seconds,
				ByteBufCodecs.VAR_INT, Pouch::limit,
				Pouch::new);
	}

	/** O que muda o tempo todo: objetivo, medidor da masmorra, texto do que dá para usar e a bolsa. */
	public record Status(Optional<Meter> goal, Optional<Meter> meter, Optional<Component> prompt, Pouch pouch) implements CustomPacketPayload {
		public static final Type<Status> TYPE = Codecs.type("dungeon_status");
		public static final StreamCodec<RegistryFriendlyByteBuf, Status> CODEC = StreamCodec.composite(
				ByteBufCodecs.optional(Meter.CODEC), Status::goal,
				ByteBufCodecs.optional(Meter.CODEC), Status::meter,
				ByteBufCodecs.optional(ComponentSerialization.STREAM_CODEC), Status::prompt,
				Pouch.CODEC, Status::pouch,
				Status::new);

		@Override
		public Type<Status> type() {
			return TYPE;
		}
	}

	public record Message(Component title, Component text) implements CustomPacketPayload {
		public static final Type<Message> TYPE = Codecs.type("dungeon_message");
		public static final StreamCodec<RegistryFriendlyByteBuf, Message> CODEC = StreamCodec.composite(
				ComponentSerialization.STREAM_CODEC, Message::title,
				ComponentSerialization.STREAM_CODEC, Message::text,
				Message::new);

		@Override
		public Type<Message> type() {
			return TYPE;
		}
	}

	public record Option(Component name, Component text, String icon) {
		static final StreamCodec<RegistryFriendlyByteBuf, Option> CODEC = StreamCodec.composite(
				ComponentSerialization.STREAM_CODEC, Option::name,
				ComponentSerialization.STREAM_CODEC, Option::text,
				Codecs.SHORT_TEXT, Option::icon,
				Option::new);
	}

	/** Pergunta com até quatro respostas. O jogo não para enquanto ela está aberta. Com {@code firm} ela só fecha respondida. */
	public record Question(int id, Component title, Component note, List<Option> options, boolean firm) implements CustomPacketPayload {
		public static final Type<Question> TYPE = Codecs.type("dungeon_question");
		public static final StreamCodec<RegistryFriendlyByteBuf, Question> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Question::id,
				ComponentSerialization.STREAM_CODEC, Question::title,
				ComponentSerialization.STREAM_CODEC, Question::note,
				Option.CODEC.apply(ByteBufCodecs.list(4)), Question::options,
				ByteBufCodecs.BOOL, Question::firm,
				Question::new);

		@Override
		public Type<Question> type() {
			return TYPE;
		}
	}

	public record Found(List<ItemStack> items) implements CustomPacketPayload {
		public static final Type<Found> TYPE = Codecs.type("dungeon_found");
		public static final StreamCodec<RegistryFriendlyByteBuf, Found> CODEC = StreamCodec.composite(
				ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list(16)), Found::items,
				Found::new);

		@Override
		public Type<Found> type() {
			return TYPE;
		}
	}

	/** Sala já vista. {@code state} é 0 só vista, 1 em luta e 2 vencida. */
	public record RoomView(int id, String kind, int x, int z, int rx, int rz, int state) {
		static final StreamCodec<ByteBuf, RoomView> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, RoomView::id,
				Codecs.SHORT_TEXT, RoomView::kind,
				ByteBufCodecs.VAR_INT, RoomView::x,
				ByteBufCodecs.VAR_INT, RoomView::z,
				ByteBufCodecs.VAR_INT, RoomView::rx,
				ByteBufCodecs.VAR_INT, RoomView::rz,
				ByteBufCodecs.VAR_INT, RoomView::state,
				RoomView::new);
	}

	/** Caminho já visto. {@code lock} é a chave que falta, ou vazio quando está livre; {@code points} são pares x e z. */
	public record PathView(String lock, List<Integer> points) {
		static final StreamCodec<ByteBuf, PathView> CODEC = StreamCodec.composite(
				Codecs.SHORT_TEXT, PathView::lock,
				ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(512)), PathView::points,
				PathView::new);
	}

	public record MapView(List<RoomView> rooms, List<PathView> paths) implements CustomPacketPayload {
		public static final Type<MapView> TYPE = Codecs.type("dungeon_map");
		public static final StreamCodec<RegistryFriendlyByteBuf, MapView> CODEC = StreamCodec.composite(
				RoomView.CODEC.apply(ByteBufCodecs.list(64)), MapView::rooms,
				PathView.CODEC.apply(ByteBufCodecs.list(128)), MapView::paths,
				MapView::new);

		@Override
		public Type<MapView> type() {
			return TYPE;
		}
	}

	/** Zona de perigo nova. O cliente conta o aviso e a duração sozinho. */
	public record Zone(int id, int shape, double x, double y, double z, float r, float length, float width, float angle, float arc, float speed, int warn, int life,
			int color, String look) implements CustomPacketPayload {
		public static final Type<Zone> TYPE = Codecs.type("dungeon_zone");
		public static final StreamCodec<RegistryFriendlyByteBuf, Zone> CODEC = StreamCodec.ofMember(Zone::write, Zone::new);

		private Zone(RegistryFriendlyByteBuf buffer) {
			this(buffer.readVarInt(), buffer.readVarInt(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
					buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readVarInt(), buffer.readVarInt(), buffer.readInt(), buffer.readUtf(32));
		}

		private void write(RegistryFriendlyByteBuf buffer) {
			buffer.writeVarInt(id);
			buffer.writeVarInt(shape);
			buffer.writeDouble(x);
			buffer.writeDouble(y);
			buffer.writeDouble(z);
			buffer.writeFloat(r);
			buffer.writeFloat(length);
			buffer.writeFloat(width);
			buffer.writeFloat(angle);
			buffer.writeFloat(arc);
			buffer.writeFloat(speed);
			buffer.writeVarInt(warn);
			buffer.writeVarInt(life);
			buffer.writeInt(color);
			buffer.writeUtf(look, 32);
		}

		@Override
		public Type<Zone> type() {
			return TYPE;
		}
	}

	public record ZoneMove(int id, double x, double z, float angle) implements CustomPacketPayload {
		public static final Type<ZoneMove> TYPE = Codecs.type("dungeon_zone_move");
		public static final StreamCodec<RegistryFriendlyByteBuf, ZoneMove> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, ZoneMove::id,
				ByteBufCodecs.DOUBLE, ZoneMove::x,
				ByteBufCodecs.DOUBLE, ZoneMove::z,
				ByteBufCodecs.FLOAT, ZoneMove::angle,
				ZoneMove::new);

		@Override
		public Type<ZoneMove> type() {
			return TYPE;
		}
	}

	public record ZoneGone(int id) implements CustomPacketPayload {
		public static final Type<ZoneGone> TYPE = Codecs.type("dungeon_zone_gone");
		public static final StreamCodec<RegistryFriendlyByteBuf, ZoneGone> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, ZoneGone::id,
				ZoneGone::new);

		@Override
		public Type<ZoneGone> type() {
			return TYPE;
		}
	}

	/** {@code raise} 0 é o tentáculo deitado no chão e 1 é ele em pé. */
	public record Arm(double x, double y, double z, float angle, float raise) {
		static final StreamCodec<ByteBuf, Arm> CODEC = StreamCodec.composite(
				ByteBufCodecs.DOUBLE, Arm::x,
				ByteBufCodecs.DOUBLE, Arm::y,
				ByteBufCodecs.DOUBLE, Arm::z,
				ByteBufCodecs.FLOAT, Arm::angle,
				ByteBufCodecs.FLOAT, Arm::raise,
				Arm::new);
	}

	/** Pose da criatura gigante. Os ângulos seguem a planta: 0 olha para o sul e cresce para o leste. */
	public record Titan(String portal, double x, double y, double z, float scale, float yaw, float tilt, float awake, float fire, float beat, boolean hunt, boolean fly,
			Optional<Arm> arm) implements CustomPacketPayload {
		public static final Type<Titan> TYPE = Codecs.type("dungeon_titan");
		public static final StreamCodec<RegistryFriendlyByteBuf, Titan> CODEC = StreamCodec.ofMember(Titan::write, Titan::new);
		private static final StreamCodec<ByteBuf, Optional<Arm>> ARM = ByteBufCodecs.optional(Arm.CODEC);

		private Titan(RegistryFriendlyByteBuf buffer) {
			this(buffer.readUtf(32), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat(),
					buffer.readFloat(), buffer.readFloat(), buffer.readBoolean(), buffer.readBoolean(), ARM.decode(buffer));
		}

		private void write(RegistryFriendlyByteBuf buffer) {
			buffer.writeUtf(portal, 32);
			buffer.writeDouble(x);
			buffer.writeDouble(y);
			buffer.writeDouble(z);
			buffer.writeFloat(scale);
			buffer.writeFloat(yaw);
			buffer.writeFloat(tilt);
			buffer.writeFloat(awake);
			buffer.writeFloat(fire);
			buffer.writeFloat(beat);
			buffer.writeBoolean(hunt);
			buffer.writeBoolean(fly);
			ARM.encode(buffer, arm);
		}

		@Override
		public Type<Titan> type() {
			return TYPE;
		}
	}

	/** Empurrão em blocos por tick. Com {@code steady} ele se repete a cada tick até chegar outro. */
	public record Push(double x, double y, double z, boolean steady) implements CustomPacketPayload {
		public static final Type<Push> TYPE = Codecs.type("dungeon_push");
		public static final StreamCodec<RegistryFriendlyByteBuf, Push> CODEC = StreamCodec.composite(
				ByteBufCodecs.DOUBLE, Push::x,
				ByteBufCodecs.DOUBLE, Push::y,
				ByteBufCodecs.DOUBLE, Push::z,
				ByteBufCodecs.BOOL, Push::steady,
				Push::new);

		@Override
		public Type<Push> type() {
			return TYPE;
		}
	}

	/** O sopro da montanha: {@code strength} é até onde ele já chegou, contando do ponto dado. */
	public record Mood(String kind, float strength, double x, double y, double z) implements CustomPacketPayload {
		public static final Type<Mood> TYPE = Codecs.type("dungeon_mood");
		public static final StreamCodec<RegistryFriendlyByteBuf, Mood> CODEC = StreamCodec.composite(
				Codecs.SHORT_TEXT, Mood::kind,
				ByteBufCodecs.FLOAT, Mood::strength,
				ByteBufCodecs.DOUBLE, Mood::x,
				ByteBufCodecs.DOUBLE, Mood::y,
				ByteBufCodecs.DOUBLE, Mood::z,
				Mood::new);

		@Override
		public Type<Mood> type() {
			return TYPE;
		}
	}

	/** {@code turns} são quartos de volta a partir do sul, no sentido do leste. */
	public record PortalView(int id, String kind, BlockPos at, int turns, int color) {
		static final StreamCodec<ByteBuf, PortalView> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, PortalView::id,
				Codecs.SHORT_TEXT, PortalView::kind,
				BlockPos.STREAM_CODEC, PortalView::at,
				ByteBufCodecs.VAR_INT, PortalView::turns,
				ByteBufCodecs.INT, PortalView::color,
				PortalView::new);
	}

	/** Todos os portais por perto. Substitui a lista anterior. */
	public record Portals(List<PortalView> portals) implements CustomPacketPayload {
		public static final Type<Portals> TYPE = Codecs.type("dungeon_portals");
		public static final StreamCodec<ByteBuf, Portals> CODEC = PortalView.CODEC.apply(ByteBufCodecs.list(64)).map(Portals::new, Portals::portals);

		@Override
		public Type<Portals> type() {
			return TYPE;
		}
	}

	/** Resposta a uma {@link Question}. Número negativo é pergunta de portal. O servidor confere o número da pergunta e a opção. */
	public record Answer(int id, int option) implements CustomPacketPayload {
		public static final Type<Answer> TYPE = Codecs.type("dungeon_answer");
		public static final StreamCodec<RegistryFriendlyByteBuf, Answer> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Answer::id,
				ByteBufCodecs.VAR_INT, Answer::option,
				Answer::new);

		@Override
		public Type<Answer> type() {
			return TYPE;
		}
	}
}
