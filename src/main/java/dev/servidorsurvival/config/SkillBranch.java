package dev.servidorsurvival.config;

/** {@code classId} nulo libera o ramo para todos. Com {@code book}, o ramo só aparece na árvore daquele livro. */
public record SkillBranch(String id, String name, String classId, String book) {
	public SkillBranch(String id, String name, String classId) {
		this(id, name, classId, null);
	}
}
