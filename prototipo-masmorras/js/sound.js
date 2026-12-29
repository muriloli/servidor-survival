(function () {
	const D = globalThis.Dungeon;
	let audio = null, noise = null, master = null;

	// Cada som: [tipo, frequência inicial, final, duração, volume] ou ruído filtrado.
	const SOUNDS = {
		swing: [['noise', 2400, 900, 0.09, 0.12]], hit: [['noise', 900, 300, 0.09, 0.35], ['square', 170, 80, 0.07, 0.12]], hurt: [['sawtooth', 260, 120, 0.16, 0.2], ['noise', 700, 300, 0.1, 0.2]],
		blocked: [['triangle', 1500, 1200, 0.08, 0.2]], bow: [['noise', 1800, 500, 0.12, 0.18]], coin: [['square', 1250, 1250, 0.05, 0.07], ['square', 1650, 1650, 0.1, 0.07, 0.05]], pickup: [['sine', 700, 1300, 0.09, 0.14]],
		chest: [['noise', 300, 500, 0.3, 0.22], ['triangle', 420, 660, 0.35, 0.12, 0.12]], key: [['triangle', 880, 880, 0.1, 0.16], ['triangle', 1320, 1320, 0.25, 0.16, 0.1]], seal: [['triangle', 330, 660, 0.4, 0.2], ['sine', 660, 990, 0.5, 0.12, 0.15]],
		unlock: [['noise', 1200, 400, 0.14, 0.28], ['square', 220, 180, 0.12, 0.09, 0.1]], gate: [['noise', 420, 160, 0.35, 0.45], ['square', 90, 60, 0.3, 0.12]], clear: [['triangle', 523, 523, 0.14, 0.15], ['triangle', 659, 659, 0.14, 0.15, 0.12], ['triangle', 784, 784, 0.3, 0.15, 0.24]],
		bell: [['sine', 880, 875, 0.9, 0.22], ['sine', 2210, 2200, 0.5, 0.06]], drink: [['sine', 320, 520, 0.1, 0.15], ['sine', 360, 560, 0.1, 0.15, 0.14]], roar: [['sawtooth', 120, 55, 0.8, 0.3], ['noise', 500, 150, 0.7, 0.3]], thud: [['sine', 110, 40, 0.3, 0.5], ['noise', 300, 100, 0.2, 0.35]],
		blast: [['noise', 900, 120, 0.4, 0.45], ['sine', 100, 40, 0.3, 0.3]], thunder: [['noise', 2500, 90, 0.8, 0.5]], cast: [['sine', 500, 900, 0.25, 0.12]], warp: [['sine', 900, 200, 0.3, 0.18]], portal: [['sine', 200, 700, 0.6, 0.18]], fall: [['sine', 500, 120, 0.4, 0.2]],
		dodge: [['noise', 700, 1700, 0.12, 0.14]], break: [['noise', 1400, 300, 0.2, 0.35]], lever: [['square', 500, 350, 0.05, 0.14]], push: [['noise', 260, 200, 0.3, 0.35]], fire: [['noise', 500, 1400, 0.3, 0.22]], totem: [['triangle', 440, 1320, 0.8, 0.25]],
		death: [['noise', 600, 200, 0.14, 0.18], ['sawtooth', 180, 60, 0.2, 0.09]], fuse: [['noise', 3000, 3500, 0.5, 0.12]], steam: [['noise', 3000, 1200, 0.6, 0.28]], cart: [['noise', 350, 300, 0.6, 0.35]], leaves: [['noise', 1800, 1000, 0.25, 0.2]], wind: [['noise', 500, 900, 0.9, 0.25]], heal: [['sine', 620, 930, 0.18, 0.12]],
		open: [['triangle', 500, 600, 0.06, 0.08]], heart: [['sine', 70, 45, 0.18, 0.4]], win: [['triangle', 523, 523, 0.16, 0.18], ['triangle', 659, 659, 0.16, 0.18, 0.15], ['triangle', 784, 784, 0.16, 0.18, 0.3], ['triangle', 1047, 1047, 0.5, 0.2, 0.45]], lose: [['triangle', 392, 370, 0.3, 0.18], ['triangle', 294, 262, 0.6, 0.18, 0.28]],
	};
	const ALIAS = { breath: 'fire', slime: 'pickup', whistle: 'cast', zap: 'cast', ghast: 'roar', whine: 'roar', cheer: 'clear', reflect: 'blocked', rise: 'push', mobSwing: 'swing', spawn: 'push' };

	D.Sound = {
		on: true,
		start() {
			if (audio) return audio.resume();
			audio = new AudioContext();
			master = audio.createGain();
			master.gain.value = 0.6;
			master.connect(audio.destination);
			noise = audio.createBuffer(1, audio.sampleRate, audio.sampleRate);
			const data = noise.getChannelData(0);
			for (let i = 0; i < data.length; i++) data[i] = Math.random() * 2 - 1;
		},
		play(id, { gain = 1, pan = 0, pitch = 1 } = {}) {
			if (!audio || !this.on || gain < 0.03) return;
			const now = audio.currentTime;
			if (now - (this.last?.[id] ?? -1) < 0.035) return;
			(this.last ??= {})[id] = now;
			for (const [type, from, to, time, volume, delay = 0] of SOUNDS[id] ?? SOUNDS[ALIAS[id]] ?? SOUNDS.open) {
				const at = now + delay;
				const envelope = audio.createGain();
				envelope.gain.setValueAtTime(volume * gain, at);
				envelope.gain.exponentialRampToValueAtTime(0.0008, at + time);
				const panner = audio.createStereoPanner();
				panner.pan.value = pan;
				envelope.connect(panner).connect(master);
				if (type === 'noise') {
					const source = audio.createBufferSource(), filter = audio.createBiquadFilter();
					source.buffer = noise;
					filter.type = 'bandpass';
					filter.frequency.setValueAtTime(from * pitch, at);
					filter.frequency.exponentialRampToValueAtTime(to * pitch, at + time);
					source.connect(filter).connect(envelope);
					source.start(at, Math.random() * 0.5, time + 0.05);
				} else {
					const source = audio.createOscillator();
					source.type = type;
					source.frequency.setValueAtTime(from * pitch, at);
					source.frequency.exponentialRampToValueAtTime(to * pitch, at + time);
					source.connect(envelope);
					source.start(at);
					source.stop(at + time + 0.02);
				}
			}
		},
		/** Zumbido contínuo. Fica mais alto e mais grave quanto mais perto do perigo. */
		hum(level, pitch = 1) {
			if (!audio) return;
			if (!this.drone) {
				const gain = audio.createGain(), filter = audio.createBiquadFilter();
				gain.gain.value = 0;
				filter.type = 'lowpass';
				const voices = [55, 55.7, 82.1].map((frequency) => {
					const voice = audio.createOscillator();
					voice.type = 'sawtooth';
					voice.frequency.value = frequency;
					voice.connect(filter);
					voice.start();
					return [voice, frequency];
				});
				filter.connect(gain).connect(master);
				this.drone = { gain, filter, voices };
			}
			const { gain, filter, voices } = this.drone, now = audio.currentTime;
			gain.gain.setTargetAtTime(this.on ? level * 0.3 : 0, now, 0.3);
			filter.frequency.setTargetAtTime(70 + level * 260, now, 0.3);
			for (const [voice, frequency] of voices) voice.frequency.setTargetAtTime(frequency * pitch, now, 0.3);
		},
		at(id, event, player) {
			const dx = event.x - player.x, dz = event.z - player.z;
			const distance = Math.hypot(dx, dz);
			const side = -(dx * Math.cos(player.yaw) - dz * Math.sin(player.yaw)) / (distance || 1);
			this.play(id, { gain: 1 / (1 + distance * 0.13), pan: D.clamp(side * Math.min(1, distance / 6), -0.8, 0.8), pitch: event.pitch });
		},
	};
})();
