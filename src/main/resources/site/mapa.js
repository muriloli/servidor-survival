// Onde não há peça 3D, a página lê a altura do chão na cor de um ponto da imagem de longe, e o verde vale 256 blocos.
// Navegadores como o Brave mudam essa cor em um grau contra rastreadores, e a câmera saltava. Fora do mapa a altura virava zero.
(() => {
	const LEVELS = [-256, 0, 256];
	const SEA_LEVEL = 64;
	const map = Object.getPrototypeOf(window.bluemap.mapViewer.map);
	const originalHeight = map.terrainHeightAt;
	let last = SEA_LEVEL;

	map.terrainHeightAt = function (x, z) {
		const onlyModels = Object.create(this, {lowresTileManager: {value: []}});
		const exact = originalHeight.call(onlyModels, x, z);

		if (exact !== false) {
			last = exact;
			return last;
		}

		const read = originalHeight.call(this, x, z);

		if (read !== false) {
			last = LEVELS.map(level => read + level).reduce((best, height) => Math.abs(height - last) < Math.abs(best - last) ? height : best);
		}

		return last;
	};
})();

(() => {
	const back = document.createElement('a');
	back.href = '/';
	back.textContent = '← Voltar ao painel';
	back.style.cssText = 'position:fixed;left:.5rem;bottom:.5rem;z-index:10;padding:.4rem .8rem;background:#12171a;color:#e9eeea;font:600 14px system-ui,sans-serif;text-decoration:none';
	document.body.append(back);
})();
