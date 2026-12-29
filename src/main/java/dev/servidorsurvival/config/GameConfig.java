package dev.servidorsurvival.config;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Todos os números do jogo. O servidor lê dos arquivos e envia ao cliente, que só usa para exibir. */
public record GameConfig(Economy economy, Progression progression, Statuses statuses, Skills skills, Classes classes, Quests quests, ClanRules clans, SeasonRules season,
		TeleportRules teleport, ContractRules contracts, ForgeRules forge, DungeonRules dungeons) {
	public record Statuses(List<StatusDefinition> statuses) {
		public Statuses {
			statuses = Checks.copy(statuses);
			Checks.uniqueIds(statuses, StatusDefinition::id, "statuses.json");
		}
	}

	public record Skills(List<SkillBranch> branches, List<SkillNode> nodes) {
		public Skills {
			branches = Checks.copy(branches);
			nodes = Checks.copy(nodes);
			Checks.uniqueIds(branches, SkillBranch::id, "skills.json");
			Checks.uniqueIds(nodes, SkillNode::id, "skills.json");

			for (SkillNode node : nodes) {
				Checks.require(branches.stream().anyMatch(branch -> branch.id().equals(node.branch())), "skills.json: ramo desconhecido em " + node.id());

				for (String required : node.requires()) {
					Checks.require(nodes.stream().anyMatch(other -> other.id().equals(required)), "skills.json: " + node.id() + " exige " + required + ", que não existe");
				}
			}
		}
	}

	public record Classes(List<ClassDefinition> classes) {
		public Classes {
			classes = Checks.copy(classes);
			Checks.uniqueIds(classes, ClassDefinition::id, "classes.json");
		}
	}

	public record Quests(int dailyCount, int dailyKeepDays, int weeklyCount, int clanCount, List<QuestDefinition> quests) {
		public Quests {
			quests = Checks.copy(quests);
			Checks.uniqueIds(quests, QuestDefinition::id, "quests.json");
			Checks.require(dailyCount >= 0 && dailyKeepDays > 0 && weeklyCount >= 0 && clanCount >= 0, "quests.json: quantidades inválidas");
		}

		public List<QuestDefinition> ofKind(QuestDefinition.Kind kind) {
			return quests.stream().filter(quest -> quest.kind() == kind).toList();
		}
	}

	public GameConfig {
		for (SkillBranch branch : skills.branches()) {
			String classId = branch.classId();
			Checks.require(classId == null || classes.classes().stream().anyMatch(type -> type.id().equals(classId)),
					"skills.json: o ramo " + branch.id() + " usa a classe " + classId + ", que não existe");
		}
	}

	public Optional<StatusDefinition> status(String id) {
		return statuses.statuses().stream().filter(status -> status.id().equals(id)).findFirst();
	}

	public Optional<SkillNode> skill(String id) {
		return skills.nodes().stream().filter(node -> node.id().equals(id)).findFirst();
	}

	public SkillBranch branch(SkillNode node) {
		return skills.branches().stream().filter(branch -> branch.id().equals(node.branch())).findFirst().orElseThrow();
	}

	public Optional<ClassDefinition> classById(String id) {
		return classes.classes().stream().filter(type -> type.id().equals(id)).findFirst();
	}

	/** Soma de uma vantagem nas habilidades e na classe do jogador. */
	public double perk(String classId, Collection<String> skills, String perk) {
		return effects(classId, skills).filter(effect -> perk.equals(effect.perk())).mapToDouble(Effect::amount).sum();
	}

	private Stream<Effect> effects(String classId, Collection<String> skills) {
		return Stream.concat(
				skills.stream().flatMap(id -> skill(id).stream()).flatMap(node -> node.effects().stream()),
				classById(classId).stream().flatMap(type -> type.effects().stream()));
	}

	public Optional<QuestDefinition> quest(String id) {
		return quests.quests().stream().filter(quest -> quest.id().equals(id)).findFirst();
	}
}
