/** Jogadores inventados. No servidor, estes números já existem: são os mesmos rankings do site. */
const PLAYERS = [
	{ name: 'Brasa77', level: 29, clan: 'VALE', quests: 47, look: ['#e0ac7e', '#8a2f1c', '#b5402a', '#3a3f4d'] },
	{ name: 'TiaDoPao', level: 28, clan: 'VALE', quests: 49, look: ['#c98f63', '#e9e2d3', '#e8d9b0', '#7a5230'] },
	{ name: 'Marreco', level: 27, clan: 'CINZA', quests: 44, look: ['#f0c39a', '#2f6f46', '#3f8a59', '#4a4038'] },
	{ name: 'Juba_', level: 26, clan: 'PONTE', quests: 45, look: ['#8d5a3b', '#d79a2b', '#2f5f8f', '#2b2b33'] },
	{ name: 'LuaCheia', level: 25, clan: 'TATU', quests: 40, look: ['#f3d2b3', '#3b3560', '#6c63a8', '#25223d'] },
	{ name: 'Cascalho', level: 22, clan: 'CINZA', quests: 36, look: ['#b98058', '#5c5c60', '#83858c', '#46474d'] },
	{ name: 'Nortista', level: 21, clan: 'PONTE', quests: 37, look: ['#a86f48', '#1f1a17', '#d8b23c', '#355070'] },
	{ name: 'Pipoca', level: 19, clan: 'VALE', quests: 31, look: ['#f0c39a', '#b5652a', '#e6e6e6', '#a83232'] },
	{ name: 'VovoCreeper', level: 18, clan: 'CINZA', quests: 33, look: ['#6fae5a', '#d9d9d9', '#4d7d3f', '#2f4d28'] },
	{ name: 'Tatu_Bola', level: 16, clan: 'TATU', quests: 28, look: ['#96633f', '#4b3423', '#8a6a4a', '#5a4632'] },
];
const YOU = { name: 'Você', level: 12, quests: 21, place: { level: 13, quests: 12 }, look: ['#e0ac7e', '#3a2a1e', '#3aa6a6', '#3b3f8f'] };
const CLANS = [
	{ tag: 'VALE', name: 'Guardiões do Vale', heart: 2 },
	{ tag: 'CINZA', name: 'Irmandade Cinza', heart: 1 },
	{ tag: 'PONTE', name: 'Ponte Velha', heart: 1 },
	{ tag: 'TATU', name: 'Toca do Tatu', heart: 1 },
];
const SEASON = 'Temporada 1, semana 2';

/** XP acumulado até um nível, pela curva do servidor: 100 + 10 x N. */
const xpAt = level => (level - 1) * 100 + 5 * level * (level - 1);

for (const clan of CLANS) {
	const members = PLAYERS.filter(player => player.clan === clan.tag);
	clan.members = members.length;
	clan.xp = members.reduce((sum, player) => sum + xpAt(player.level), 0);
}
