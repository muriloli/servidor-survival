const path = require('node:path');
const base = path.join(__dirname, '..', 'js');
for (const file of ['core', 'blocks', 'mobs', 'rules', 'types-surface', 'types-deep', 'forms', 'world', 'mission', 'props', 'dress', 'generate', 'portal-kit', 'vast', 'vast-lands', 'types-vast', 'hordes', 'game', 'rooms', 'ai', 'mechanics', 'vast-game', 'boss', 'bot']) {
	try {
		require(path.join(base, `${file}.js`));
	} catch (error) {
		if (error.code !== 'MODULE_NOT_FOUND') throw error;
	}
}
module.exports = globalThis.Dungeon;
