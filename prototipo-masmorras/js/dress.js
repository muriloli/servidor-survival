(function () {
	const D = globalThis.Dungeon;
	const B = D.Blocks;

	/** Mapa de ocupação de uma sala, para objetos e enfeites não se atropelarem nem fecharem portas. */
	class Stage {
		constructor(world, room, rng) {
			this.world = world;
			this.room = room;
			this.rng = rng;
			this.w = room.rx * 2 + 1;
			this.d = room.rz * 2 + 1;
			this.taken = new Uint8Array(this.w * this.d);
			this.columns = [];
			world.eachColumn(room, 0, (dx, dz) => this.columns.push([dx, dz]));
			this.edges = this.columns.filter(([dx, dz]) => D.DIRS.some(([a, b]) => !D.insideRoom(room, dx + a, dz + b)));
			this.keepDoors();
			if (room.pit) for (const [dx, dz] of this.columns) if (this.loose(dx, dz)) this.take(dx, dz, 2);
		}

		/** Piso que cai quando alguém pisa. */
		loose(dx, dz) {
			return this.world.areaAt(this.room.x + dx, this.room.y - 1, this.room.z + dz) >= D.VOID_AREA;
		}

		index(dx, dz) {
			return dx + this.room.rx + (dz + this.room.rz) * this.w;
		}

		keepDoors() {
			for (const li of this.room.links) {
				const link = this.world.plan.links[li];
				if (!link.path) continue;
				const end = link.a === this.room.id ? link.path[0] : link.path.at(-1);
				const dir = link.a === this.room.id ? (end[3] + 2) % 4 : end[3];
				const [ix, iz] = D.DIRS[dir];
				for (let k = 0; k <= 5; k++) for (let s = -2; s <= 2; s++) {
					this.take(end[0] - this.room.x + ix * k + (ix ? 0 : s), end[2] - this.room.z + iz * k + (ix ? s : 0), 2);
				}
			}
		}

		take(dx, dz, value = 1) {
			if (Math.abs(dx) > this.room.rx || Math.abs(dz) > this.room.rz) return;
			const i = this.index(dx, dz);
			if (this.taken[i] !== 1) this.taken[i] = value;
		}

		free(dx, dz, margin = 0) {
			for (let z = dz - margin; z <= dz + margin; z++) for (let x = dx - margin; x <= dx + margin; x++) {
				if (!D.insideRoom(this.room, x, z)) {
					if (x === dx && z === dz) return false;
					continue;
				}
				if (this.taken[this.index(x, z)]) return false;
			}
			return true;
		}

		/** Procura um lugar livre. `near`: 'edge' encosta na parede, 'middle' foge dela. */
		find(margin = 1, near = 'any', tries = 40) {
			const source = near === 'edge' ? this.edges : this.columns;
			for (let k = 0; k < tries; k++) {
				const [dx, dz] = this.rng.pick(source);
				if (near === 'middle' && Math.hypot(dx / this.room.rx, dz / this.room.rz) > 0.72) continue;
				if (this.free(dx, dz, margin)) return [dx, dz];
			}
			return null;
		}

		get(dx, y, dz) {
			return this.world.get(this.room.x + dx, this.room.y + y, this.room.z + dz);
		}

		air(dx, y, dz) {
			return this.get(dx, y, dz) === B.AIR;
		}

		/** Só enche ar: nunca cava parede nem piso. */
		put(dx, y, dz, id, meta = 0) {
			if (this.air(dx, y, dz)) this.world.set(this.room.x + dx, this.room.y + y, this.room.z + dz, id, meta);
		}

		floor(dx, dz, id) {
			if (this.get(dx, -1, dz) > 1 && this.air(dx, 0, dz)) this.world.set(this.room.x + dx, this.room.y - 1, this.room.z + dz, id);
		}

		top(dx, dz) {
			let y = 0;
			while (y < 40 && this.air(dx, y, dz)) y++;
			return y;
		}

		hasCeiling(dx, dz) {
			return this.get(dx, this.top(dx, dz), dz) > 1;
		}
	}
	D.Stage = Stage;

	const wallDirection = (stage, dx, dz) => D.DIRS.findIndex(([a, b]) => !D.insideRoom(stage.room, dx + a, dz + b));

	const stamps = D.Stamps = {
		pillars(s, theme) {
			const { rx, rz } = s.room;
			const px = Math.max(3, Math.round(rx * 0.55)), pz = Math.max(3, Math.round(rz * 0.55));
			const spots = [[px, pz], [-px, pz], [px, -pz], [-px, -pz]];
			if (rx >= 9) spots.push([px, 0], [-px, 0]);
			for (const [dx, dz] of spots) {
				if (!s.free(dx, dz, 1)) continue;
				const top = Math.min(s.top(dx, dz), 14);
				for (let y = 0; y < top; y++) s.put(dx, y, dz, y === 0 || y === top - 1 ? theme.accent : theme.pillar);
				s.take(dx, dz);
			}
		},
		brokenPillars(s, theme) {
			for (let k = 0; k < 3; k++) {
				const spot = s.find(1, 'middle');
				if (!spot) return;
				const height = s.rng.int(1, 3);
				for (let y = 0; y < height; y++) s.put(spot[0], y, spot[1], theme.pillar);
				s.take(...spot);
			}
		},
		tombs(s, theme, lid) {
			for (let k = 0; k < s.rng.int(2, 5); k++) {
				const spot = s.find(2);
				if (!spot) return;
				const [dx, dz] = spot;
				s.put(dx, 0, dz, theme.accent);
				s.put(dx, 0, dz + 1, theme.accent);
				if (typeof lid === 'string' && k === 0) s.put(dx, 1, dz, lid);
				else s.put(dx, 1, dz, s.rng.chance(0.4) ? 'candle' : theme.stairs, 1);
				s.take(dx, dz), s.take(dx, dz + 1);
			}
		},
		webs(s) {
			for (const [dx, dz] of s.rng.shuffle(s.edges).slice(0, 5)) {
				const top = s.top(dx, dz) - 1;
				if (top > 2 && s.hasCeiling(dx, dz)) s.put(dx, top, dz, 'cobweb');
			}
		},
		skulls(s, theme) {
			for (let k = 0; k < 2; k++) {
				const spot = s.find(1, 'edge');
				if (!spot) return;
				s.put(spot[0], 0, spot[1], theme.pillar);
				s.put(spot[0], 1, spot[1], 'skeleton_skull');
				s.take(...spot);
			}
		},
		plants(s, theme, list) {
			for (const [dx, dz] of s.columns) {
				const patch = D.noise((s.room.x + dx) * 0.3, 3, (s.room.z + dz) * 0.3, s.world.seed + 11);
				if (patch < 0.52 || !s.rng.chance(0.34) || !s.air(dx, 0, dz) || s.loose(dx, dz) || s.taken[s.index(dx, dz)] === 1 || !B.solid(s.get(dx, -1, dz))) continue;
				s.put(dx, 0, dz, list[Math.floor(patch * 97) % list.length]);
			}
		},
		carpetPatch(s, theme, id) {
			for (const [dx, dz] of s.columns) {
				const patch = D.noise((s.room.x + dx) * 0.22, 7, (s.room.z + dz) * 0.22, s.world.seed + 23);
				if (patch > 0.55 && s.air(dx, 0, dz) && s.taken[s.index(dx, dz)] !== 1 && B.solid(s.get(dx, -1, dz))) s.put(dx, 0, dz, id);
			}
		},
		hanging(s, theme, id) {
			for (const [dx, dz] of s.columns) {
				if (!s.rng.chance(0.13)) continue;
				const top = s.top(dx, dz);
				if (top < 5 || !s.hasCeiling(dx, dz)) continue;
				const length = s.rng.int(1, Math.min(4, top - 3));
				for (let k = 1; k <= length; k++) s.put(dx, top - k, dz, id, 1);
			}
		},
		roots(s, theme) {
			for (let k = 0; k < 3; k++) {
				const spot = s.find(1, 'edge');
				if (!spot) return;
				let [dx, dz] = spot;
				const dir = (wallDirection(s, dx, dz) + 2) % 4;
				const top = s.top(dx, dz);
				for (let y = 0; y < Math.min(top, 5); y++) s.put(dx, y, dz, theme.pillar);
				s.take(dx, dz);
				dx += D.DIRS[dir][0], dz += D.DIRS[dir][1];
				if (s.free(dx, dz)) {
					s.put(dx, 0, dz, theme.pillar);
					s.take(dx, dz);
				}
			}
		},
		logs(s, theme) {
			const spot = s.find(2);
			if (!spot) return;
			const along = s.rng.chance(0.5);
			for (let k = 0; k < 3; k++) {
				const dx = spot[0] + (along ? k - 1 : 0), dz = spot[1] + (along ? 0 : k - 1);
				s.put(dx, 0, dz, theme.pillar, along ? 1 : 2);
				s.take(dx, dz);
			}
		},
		mushroomGiant(s) {
			const spot = s.find(2);
			if (!spot) return;
			const [dx, dz] = spot;
			const top = s.top(dx, dz);
			if (top < 5) return;
			const height = Math.min(top - 2, s.rng.int(3, 6));
			const cap = s.rng.chance(0.5) ? 'red_mushroom_block' : 'brown_mushroom_block';
			for (let y = 0; y < height; y++) s.put(dx, y, dz, 'mushroom_stem');
			for (let z = -2; z <= 2; z++) for (let x = -2; x <= 2; x++) if (Math.abs(x) + Math.abs(z) < 4) s.put(dx + x, height, dz + z, cap);
			s.take(dx, dz);
		},
		trees(s, theme, [log, leaves]) {
			const count = s.room.size === 'S' ? 1 : 2;
			for (let k = 0; k < count; k++) {
				const spot = s.find(2);
				if (!spot) return;
				const [dx, dz] = spot;
				const height = Math.min(s.top(dx, dz) - 2, s.rng.int(4, 7));
				if (height < 3) return;
				for (let y = 0; y < height; y++) s.put(dx, y, dz, log);
				for (let y = height - 2; y <= height + 1; y++) {
					const r = y >= height ? 1 : 2;
					for (let z = -r; z <= r; z++) for (let x = -r; x <= r; x++) {
						if (y >= 3 && (Math.abs(x) + Math.abs(z) < r * 2 || s.rng.chance(0.4))) s.put(dx + x, y, dz + z, leaves);
					}
				}
				s.take(dx, dz);
			}
		},
		statues(s, theme) {
			const spot = s.find(1, 'edge');
			if (!spot) return;
			const [dx, dz] = spot;
			s.put(dx, 0, dz, theme.accent);
			s.put(dx, 1, dz, theme.pillar);
			s.put(dx, 2, dz, theme.pillar);
			s.put(dx, 3, dz, 'carved_pumpkin');
			s.take(dx, dz);
		},
		fountain(s, theme) {
			const spot = s.find(2, 'middle');
			if (!spot) return;
			const [dx, dz] = spot;
			for (let z = -1; z <= 1; z++) for (let x = -1; x <= 1; x++) {
				if (x || z) s.put(dx + x, 0, dz + z, theme.stairs, x ? (x > 0 ? 2 : 0) : z > 0 ? 3 : 1);
				s.take(dx + x, dz + z);
			}
			s.put(dx, 0, dz, theme.accent);
			s.put(dx, 1, dz, 'water');
		},
		hedges(s) {
			for (let k = 0; k < 2; k++) {
				const spot = s.find(2);
				if (!spot) return;
				const along = s.rng.chance(0.5);
				for (let j = -1; j <= 1; j++) {
					const dx = spot[0] + (along ? j : 0), dz = spot[1] + (along ? 0 : j);
					s.put(dx, 0, dz, 'azalea_leaves');
					s.put(dx, 1, dz, 'flowering_azalea_leaves');
					s.take(dx, dz);
				}
			}
		},
		honey(s) {
			for (const [dx, dz] of s.edges) {
				if (!s.rng.chance(0.22)) continue;
				const top = s.top(dx, dz);
				if (s.hasCeiling(dx, dz)) for (let k = 1; k <= s.rng.int(1, 2); k++) if (top - k > 2) s.put(dx, top - k, dz, 'honey_block');
			}
		},
		hives(s) {
			const spot = s.find(1, 'edge');
			if (!spot) return;
			s.put(spot[0], 0, spot[1], 'stripped_birch_wood');
			s.put(spot[0], 1, spot[1], 'bee_nest');
			s.take(...spot);
		},
		shelves(s) {
			for (const [dx, dz] of s.edges) {
				if (s.taken[s.index(dx, dz)] || !s.rng.chance(0.6)) continue;
				const top = Math.min(3, s.top(dx, dz) - 1);
				for (let y = 0; y < top; y++) s.put(dx, y, dz, y === 1 && s.rng.chance(0.2) ? 'chiseled_bookshelf' : 'bookshelf');
				s.take(dx, dz);
			}
		},
		rugs(s, theme, id) {
			const rx = Math.max(2, Math.floor(s.room.rx * 0.45)), rz = Math.max(2, Math.floor(s.room.rz * 0.45));
			for (let z = -rz; z <= rz; z++) for (let x = -rx; x <= rx; x++) {
				if (s.taken[s.index(x, z)] !== 1 && s.air(x, 0, z) && B.solid(s.get(x, -1, z))) s.put(x, 0, z, id);
			}
		},
		tables(s, theme) {
			const spot = s.find(2);
			if (!spot) return;
			s.put(spot[0], 0, spot[1], 'crafting_table');
			s.put(spot[0], 1, spot[1], 'candle');
			s.put(spot[0] + 1, 0, spot[1], theme.stairs, 0);
			s.take(...spot), s.take(spot[0] + 1, spot[1]);
		},
		pots(s) {
			for (let k = 0; k < 3; k++) {
				const spot = s.find(0, 'edge');
				if (!spot) return;
				s.put(spot[0], 0, spot[1], 'decorated_pot');
				s.take(...spot);
			}
		},
		barrels(s) {
			for (let k = 0; k < 2; k++) {
				const spot = s.find(1, 'edge');
				if (!spot) return;
				const [dx, dz] = spot;
				s.put(dx, 0, dz, 'barrel');
				if (s.rng.chance(0.6)) s.put(dx, 1, dz, s.rng.pick(['barrel', 'hay_block', 'composter']));
				s.take(dx, dz);
				for (const [a, b] of D.DIRS) {
					if (s.free(dx + a, dz + b) && s.rng.chance(0.4)) {
						s.put(dx + a, 0, dz + b, 'barrel');
						s.take(dx + a, dz + b);
						break;
					}
				}
			}
		},
		hammocks(s) {
			const spot = s.find(1);
			if (!spot || s.top(...spot) < 5) return;
			for (let k = 0; k < 3; k++) s.put(spot[0] + k - 1, 2, spot[1], 'white_wool');
		},
		chains(s, theme) {
			for (let k = 0; k < 4; k++) {
				const [dx, dz] = s.rng.pick(s.columns);
				const top = s.top(dx, dz);
				if (top < 6 || !s.hasCeiling(dx, dz)) continue;
				for (let j = 1; j <= s.rng.int(1, top - 4); j++) s.put(dx, top - j, dz, 'iron_chain');
			}
		},
		iceSpikes(s) {
			for (let k = 0; k < 3; k++) {
				const spot = s.find(1);
				if (!spot) return;
				const height = s.rng.int(2, Math.max(2, Math.min(5, s.top(...spot) - 2)));
				for (let y = 0; y < height; y++) s.put(spot[0], y, spot[1], y > height / 2 ? 'blue_ice' : 'packed_ice');
				s.take(...spot);
			}
		},
		stalagmites(s, theme, id) {
			for (let k = 0; k < 4; k++) {
				const spot = s.find(1);
				if (!spot) return;
				const top = s.top(...spot);
				const full = top < 9 && s.rng.chance(0.2);
				const height = full ? top : s.rng.int(1, 3);
				for (let y = 0; y < height; y++) s.put(spot[0], y, spot[1], id);
				if (!full && s.hasCeiling(...spot)) for (let y = 1; y <= s.rng.int(1, 2); y++) if (top - y > height + 2) s.put(spot[0], top - y, spot[1], id);
				s.take(...spot);
			}
		},
		boulders(s, theme, id) {
			for (let k = 0; k < 2; k++) {
				const spot = s.find(2);
				if (!spot) return;
				const [dx, dz] = spot;
				s.put(dx, 0, dz, id), s.put(dx + 1, 0, dz, id), s.put(dx, 0, dz + 1, id);
				if (s.rng.chance(0.6)) s.put(dx, 1, dz, id);
				s.take(dx, dz), s.take(dx + 1, dz), s.take(dx, dz + 1);
			}
		},
		rubble(s, theme, id) {
			for (const [dx, dz] of s.edges) {
				if (D.noise(dx * 0.4, 1, dz * 0.4, s.world.seed + s.room.id) > 0.58 && s.free(dx, dz)) {
					s.put(dx, 0, dz, id);
					if (s.rng.chance(0.3)) s.put(dx, 1, dz, id);
					s.take(dx, dz);
				}
			}
		},
		bones(s) {
			const spot = s.find(1);
			if (!spot) return;
			const [dx, dz] = spot;
			const height = Math.min(4, s.top(dx, dz) - 1);
			for (let y = 0; y < height; y++) s.put(dx, y, dz, 'bone_block');
			s.put(dx + 1, height - 1, dz, 'bone_block');
			s.put(dx + 2, height - 1, dz, 'bone_block');
			s.take(dx, dz);
		},
		ribs(s) {
			const { rx, rz } = s.room;
			for (let k = -1; k <= 1; k++) {
				const x = Math.round(k * rx * 0.5);
				for (const side of [1, -1]) {
					let edge = rz;
					while (edge > 2 && !D.insideRoom(s.room, x, edge * side)) edge--;
					if (!s.free(x, edge * side)) continue;
					const top = s.top(x, edge * side);
					for (let y = 0; y < Math.min(top, 6); y++) s.put(x, y, edge * side, 'bone_block');
					for (let j = 1; j < edge - 1; j++) {
						const height = s.top(x, (edge - j) * side) - 1;
						if (height > 4 && j < 4) s.put(x, height, (edge - j) * side, 'bone_block');
					}
					s.take(x, edge * side);
				}
			}
		},
		torii(s, theme) {
			for (const li of s.room.links.slice(0, 2)) {
				const link = s.world.plan.links[li];
				if (!link.path) continue;
				const end = link.a === s.room.id ? link.path[0] : link.path.at(-1);
				const dir = link.a === s.room.id ? (end[3] + 2) % 4 : end[3];
				const [ix, iz] = D.DIRS[dir];
				const ox = end[0] - s.room.x + ix * 3, oz = end[2] - s.room.z + iz * 3;
				const spots = [-3, 3].map((k) => [ox + (ix ? 0 : k), oz + (ix ? k : 0)]);
				if (!spots.every(([x, z]) => D.insideRoom(s.room, x, z) && s.top(x, z) > 5)) continue;
				for (const [x, z] of spots) {
					for (let y = 0; y < 5; y++) s.put(x, y, z, 'red_concrete');
					s.take(x, z);
				}
				for (let k = -4; k <= 4; k++) s.put(ox + (ix ? 0 : k), 5, oz + (ix ? k : 0), 'red_concrete');
			}
		},
		lanternPosts(s) {
			const spot = s.find(1, 'edge');
			if (!spot) return;
			for (let y = 0; y < 2; y++) s.put(spot[0], y, spot[1], 'cherry_fence');
			s.put(spot[0], 2, spot[1], 'lantern');
			s.take(...spot);
		},
		bells(s, theme) {
			const spot = s.find(1);
			if (!spot || s.top(...spot) < 5) return;
			for (let y = s.top(...spot) - 1; y > 3; y--) s.put(spot[0], y, spot[1], 'iron_chain');
			s.put(spot[0], 3, spot[1], 'bell', 1);
		},
		candles(s) {
			for (let k = 0; k < 5; k++) {
				const spot = s.find(0, 'edge');
				if (spot) s.put(spot[0], 0, spot[1], 'candle');
			}
		},
		beams(s, theme, [log, fence]) {
			const { rx, rz } = s.room;
			for (let k = -1; k <= 1; k++) {
				const x = Math.round(k * rx * 0.6);
				const height = s.top(x, 0) - 1;
				if (height < 3) continue;
				for (let z = -rz; z <= rz; z++) if (D.insideRoom(s.room, x, z)) s.put(x, height, z, log, 2);
				for (const side of [1, -1]) {
					let edge = rz;
					while (edge > 2 && !D.insideRoom(s.room, x, edge * side)) edge--;
					if (!s.free(x, edge * side)) continue;
					for (let y = 0; y < height; y++) s.put(x, y, edge * side, fence);
					s.take(x, edge * side);
				}
			}
		},
		ores(s, theme, id) {
			const { room, world } = s;
			for (const [dx, dz] of s.edges) {
				if (!s.rng.chance(0.12)) continue;
				const dir = wallDirection(s, dx, dz);
				if (dir < 0) continue;
				const x = room.x + dx + D.DIRS[dir][0], z = room.z + dz + D.DIRS[dir][1], y = room.y + s.rng.int(1, 3);
				if (B.opaque(world.get(x, y, z)) && !world.areaAt(x, y, z)) world.set(x, y, z, id);
			}
		},
		rails(s) {
			const z = s.rng.int(-1, 1);
			for (let x = -s.room.rx; x <= s.room.rx; x++) if (D.insideRoom(s.room, x, z) && s.air(x, 0, z)) s.put(x, 0, z, 'rail', 0);
		},
		cages(s) {
			const spot = s.find(2, 'edge');
			if (!spot) return;
			const [cx, cz] = spot;
			for (let z = -1; z <= 1; z++) for (let x = -1; x <= 1; x++) {
				if (!D.insideRoom(s.room, cx + x, cz + z) || !s.free(cx + x, cz + z)) continue;
				if (x || z) for (let y = 0; y < 3; y++) s.put(cx + x, y, cz + z, 'iron_bars');
				else s.put(cx, 0, cz, 'skeleton_skull');
				s.put(cx + x, 3, cz + z, 'polished_deepslate');
			}
			for (let z = -1; z <= 1; z++) for (let x = -1; x <= 1; x++) s.take(cx + x, cz + z);
		},
		banners(s, theme, id) {
			for (const [dx, dz] of s.rng.shuffle(s.edges).slice(0, 4)) {
				const dir = wallDirection(s, dx, dz);
				if (dir < 0 || s.top(dx, dz) < 5) continue;
				const x = s.room.x + dx + D.DIRS[dir][0], z = s.room.z + dz + D.DIRS[dir][1];
				for (let y = 2; y <= 4; y++) if (B.opaque(s.world.get(x, s.room.y + y, z))) s.world.set(x, s.room.y + y, z, id);
			}
		},
		dummies(s, theme) {
			const spot = s.find(1);
			if (!spot) return;
			s.put(spot[0], 0, spot[1], 'oak_fence');
			s.put(spot[0], 1, spot[1], 'hay_block');
			s.put(spot[0], 2, spot[1], 'carved_pumpkin');
			s.take(...spot);
		},
		bambooClump(s) {
			for (let k = 0; k < 5; k++) {
				const spot = s.find(0, 'edge');
				if (!spot) return;
				const top = Math.min(6, s.top(...spot) - 1);
				for (let y = 0; y < top; y++) s.put(spot[0], y, spot[1], 'bamboo');
				s.take(...spot);
			}
		},
		huts(s) {
			if (s.room.size === 'S') return;
			const spot = s.find(3, 'edge', 60);
			if (!spot) return;
			const [cx, cz] = spot;
			for (let z = -2; z <= 2; z++) for (let x = -2; x <= 2; x++) {
				const corner = Math.abs(x) === 2 && Math.abs(z) === 2;
				if (corner) for (let y = 0; y < 4; y++) s.put(cx + x, y, cz + z, 'spruce_log');
				s.put(cx + x, 4, cz + z, 'spruce_planks');
				if (Math.abs(x) < 2 && Math.abs(z) < 2) s.put(cx + x, 5, cz + z, 'dark_oak_planks');
				if (corner) s.take(cx + x, cz + z);
			}
		},
		cauldrons(s) {
			const spot = s.find(1);
			if (!spot) return;
			s.put(spot[0], 0, spot[1], 'cauldron');
			s.take(...spot);
		},
		corals(s) {
			for (let k = 0; k < 4; k++) {
				const spot = s.find(1);
				if (!spot) return;
				const kind = s.rng.pick(['tube', 'brain', 'bubble', 'fire', 'horn']);
				const height = s.rng.int(1, 3);
				for (let y = 0; y < height; y++) s.put(spot[0], y, spot[1], `${kind}_coral_block`);
				s.put(spot[0], height, spot[1], `${kind}_coral`);
				if (s.free(spot[0] + 1, spot[1])) s.put(spot[0] + 1, 0, spot[1], `${kind}_coral_fan`);
				s.take(...spot);
			}
		},
		sponges(s) {
			const spot = s.find(1, 'edge');
			if (!spot) return;
			s.put(spot[0], 0, spot[1], 'wet_sponge');
			s.take(...spot);
		},
		pools(s, theme, liquid) {
			const spot = s.find(2, 'any', 60);
			if (!spot) return;
			const [cx, cz] = spot;
			for (let z = -1; z <= 1; z++) for (let x = -1; x <= 1; x++) {
				if (!D.insideRoom(s.room, cx + x, cz + z) || !s.free(cx + x, cz + z)) continue;
				const wx = s.room.x + cx + x, wz = s.room.z + cz + z, y = s.room.y - 1;
				if (s.world.get(wx, y, wz) < 2) continue;
				s.world.set(wx, y, wz, liquid);
				if (!s.world.get(wx, y - 1, wz)) s.world.set(wx, y - 1, wz, s.world.pickMaterial(theme.wall, wx, y, wz));
				for (const [a, b] of D.DIRS) if (!s.world.get(wx + a, y, wz + b)) s.world.set(wx + a, y, wz + b, s.world.pickMaterial(theme.wall, wx, y, wz));
			}
			for (let z = -1; z <= 1; z++) for (let x = -1; x <= 1; x++) s.take(cx + x, cz + z);
		},
		pipes(s, theme) {
			for (let k = 0; k < 2; k++) {
				const spot = s.find(0, 'edge');
				if (!spot) return;
				const top = s.top(...spot);
				for (let y = 0; y < top; y++) s.put(spot[0], y, spot[1], y % 3 === 1 ? 'waxed_oxidized_copper' : 'lightning_rod');
				s.take(...spot);
			}
		},
		gears(s, theme) {
			const wall = s.rng.shuffle(s.edges).find(([dx, dz]) => wallDirection(s, dx, dz) >= 0 && s.top(dx, dz) > 5);
			if (!wall) return;
			const dir = wallDirection(s, ...wall);
			const [ix, iz] = D.DIRS[dir];
			const x0 = s.room.x + wall[0] + ix, z0 = s.room.z + wall[1] + iz;
			for (let a = -2; a <= 2; a++) for (let y = 0; y <= 4; y++) {
				const ring = Math.max(Math.abs(a), Math.abs(y - 2));
				const tooth = ring === 2 && (a + y) % 2 === 0;
				if (ring === 2 && !tooth) continue;
				const x = x0 + (ix ? 0 : a), z = z0 + (ix ? a : 0);
				if (B.opaque(s.world.get(x, s.room.y + y, z))) s.world.set(x, s.room.y + y, z, ring === 0 ? 'waxed_copper_bulb' : ring === 1 ? 'waxed_cut_copper' : 'waxed_copper_block');
			}
		},
		sporePods(s) {
			const spot = s.find(1);
			if (!spot) return;
			s.put(spot[0], 0, spot[1], 'shroomlight');
			s.take(...spot);
		},
		sculkPatches(s) {
			for (const [dx, dz] of s.columns) {
				if (D.noise((s.room.x + dx) * 0.2, 5, (s.room.z + dz) * 0.2, s.world.seed + 31) > 0.58) s.floor(dx, dz, s.rng.chance(0.05) ? 'sculk_catalyst' : 'sculk');
			}
		},
		brazier(s, theme) {
			const spot = s.find(1, 'edge');
			if (!spot) return;
			s.put(spot[0], 0, spot[1], theme.accent);
			s.put(spot[0], 1, spot[1], 'fire');
			s.take(...spot);
		},
		soulFire(s) {
			for (let k = 0; k < 2; k++) {
				const spot = s.find(1, 'edge');
				if (!spot) return;
				s.floor(...spot, 'soul_sand');
				s.put(spot[0], 0, spot[1], 'soul_fire');
				s.take(...spot);
			}
		},
		goldPiles(s) {
			const spot = s.find(1, 'edge');
			if (!spot) return;
			s.put(spot[0], 0, spot[1], 'gold_block');
			if (s.rng.chance(0.5)) s.put(spot[0], 1, spot[1], 'raw_gold_block');
			s.take(...spot);
		},
		forge(s, theme) {
			const spot = s.find(1, 'edge');
			if (!spot) return;
			const [dx, dz] = spot;
			s.put(dx, 0, dz, 'blast_furnace');
			s.put(dx, 1, dz, theme.accent);
			s.take(dx, dz);
			const anvil = s.find(1);
			if (anvil) {
				s.put(anvil[0], 0, anvil[1], 'anvil');
				s.take(...anvil);
			}
		},
		crystals(s, theme, id) {
			for (let k = 0; k < 2; k++) {
				const spot = s.find(1);
				if (!spot) return;
				const height = s.rng.int(1, 3);
				for (let y = 0; y < height; y++) s.put(spot[0], y, spot[1], id);
				if (id === 'amethyst_block') s.put(spot[0], height, spot[1], 'amethyst_cluster');
				s.take(...spot);
			}
		},
		chorus(s) {
			for (let k = 0; k < 2; k++) {
				const spot = s.find(1);
				if (!spot) return;
				const height = Math.min(s.top(...spot) - 1, s.rng.int(3, 6));
				for (let y = 0; y < height; y++) s.put(spot[0], y, spot[1], 'chorus_plant');
				s.put(spot[0], height, spot[1], 'chorus_flower');
				s.put(spot[0] + 1, height - 1, spot[1], 'chorus_flower');
				s.take(...spot);
			}
		},
	};

	/** Desenho do piso. A última sala tem sempre anéis, para a pessoa se situar na luta. */
	function floorPattern(s, theme) {
		const { room, rng } = s;
		const pattern = D.RoomKinds[room.kind].last ? 'rings' : room.kind === 'fonte' || room.kind === 'mercador' ? 'border' : rng.weighted([['none', 5], ['border', 2], ['cross', 1], ['checker', 1], ['rings', 1]]);
		if (pattern === 'none') return;
		for (const [dx, dz] of s.columns) {
			const distance = room.shape === 'rect' ? Math.max(Math.abs(dx) / room.rx, Math.abs(dz) / room.rz) * room.rx : Math.hypot(dx, dz);
			let paint = false;
			if (pattern === 'border') paint = s.edges.some(([a, b]) => a === dx && b === dz);
			else if (pattern === 'cross') paint = (dx === 0 || dz === 0) && Math.abs(dx + dz) < room.rx - 1;
			else if (pattern === 'checker') paint = (dx + dz) % 4 === 0 && dx % 2 === 0;
			else if (room.pit) paint = !s.loose(dx, dz) && (Math.round(distance) === room.pit[0] - 1 || Math.round(distance) === room.pit[1] + 1);
			else paint = Math.round(distance) === 5 || Math.round(distance) === room.rx - 2;
			if (paint) s.floor(dx, dz, theme.accent);
		}
	}

	/** Desníveis: palco, degrau em volta ou passarela alta para os atiradores. */
	function relief(s, theme) {
		const { room, rng } = s;
		if (room.size === 'S' || room.secret || ['fonte', 'mercador', 'altar', 'blocos', 'armadilhas'].includes(room.kind)) return;
		const kind = D.RoomKinds[room.kind].last ? 'none' : rng.weighted([['none', 3], ['ring', 2], ['stage', 3], ['ledge', room.h >= 7 ? 3 : 0]]);
		room.relief = kind;
		if (kind === 'ring') {
			for (const [dx, dz] of s.columns) {
				if (Math.max(Math.abs(dx) / room.rx, Math.abs(dz) / room.rz) > 0.78 && !s.taken[s.index(dx, dz)]) s.put(dx, 0, dz, s.world.pickMaterial(theme.floor, dx, 0, dz));
			}
			for (const [dx, dz] of s.columns) if (!s.air(dx, 0, dz)) s.take(dx, dz);
		} else if (kind === 'stage' || kind === 'ledge') {
			const size = 2;
			const spot = s.find(size, 'any', 60);
			if (!spot) return;
			const [cx, cz] = spot;
			const height = kind === 'ledge' ? 2 : 1;
			for (let z = -size; z <= size; z++) for (let x = -size; x <= size; x++) {
				if (!D.insideRoom(room, cx + x, cz + z)) continue;
				const ring = Math.max(Math.abs(x), Math.abs(z));
				if (height === 2 && ring === size) s.put(cx + x, 0, cz + z, theme.accent);
				else for (let y = 0; y < height; y++) s.put(cx + x, y, cz + z, y === height - 1 ? theme.accent : s.world.pickMaterial(theme.floor, cx + x, y, cz + z));
				s.take(cx + x, cz + z);
			}
			room.perch = { x: room.x + cx, y: room.y + height, z: room.z + cz };
		}
	}

	function placeLights(world, stages) {
		const { theme, plan } = world;
		const [id, mode] = theme.light;
		const lamp = (x, y, z, hang) => {
			if (mode === 'hang' || hang) {
				let top = y;
				while (world.get(x, top, z) === B.AIR && top < y + 16) top++;
				if (world.get(x, top, z) > 1 && top - y >= 4) {
					const drop = Math.min(3, top - y - 3);
					for (let k = 1; k < drop; k++) world.set(x, top - k, z, 'iron_chain');
					world.set(x, top - Math.max(1, drop), z, id, 1);
					return true;
				}
				return false;
			}
			if (mode === 'post') {
				for (let k = 0; k < 2; k++) world.set(x, y + k, z, theme.post ?? 'cobblestone_wall');
				world.set(x, y + 2, z, id);
				return true;
			}
			world.set(x, y, z, id);
			return true;
		};

		for (const s of stages) {
			const { room } = s;
			if (room.secret) {
				world.set(room.x - 2, room.y, room.z - 2, 'candle');
				continue;
			}
			const count = { S: 2, M: 3, L: 5, B: 8 }[room.size];
			if (mode === 'embed') {
				const walls = s.rng.shuffle(s.edges);
				let made = 0;
				for (const [dx, dz] of walls) {
					if (made >= count + 1) break;
					const dir = wallDirection(s, dx, dz);
					if (dir < 0) continue;
					const x = room.x + dx + D.DIRS[dir][0], z = room.z + dz + D.DIRS[dir][1], y = room.y + 2;
					if (B.opaque(world.get(x, y, z)) && !world.areaAt(x, y, z)) {
						world.set(x, y, z, id);
						made++;
					}
				}
				if (room.size !== 'S') {
					const top = s.top(0, 0);
					if (s.hasCeiling(0, 0)) world.set(room.x, room.y + top, room.z, id);
				}
				continue;
			}
			for (let k = 0; k < count; k++) {
				const spot = mode === 'hang' ? s.rng.pick(s.columns) : s.find(1, 'edge', 60);
				if (!spot || !s.air(spot[0], 0, spot[1])) continue;
				if (mode === 'hang') {
					if (s.air(spot[0], 3, spot[1])) lamp(room.x + spot[0], room.y, room.z + spot[1]);
				} else if (lamp(room.x + spot[0], room.y, room.z + spot[1])) {
					s.take(...spot);
				}
			}
		}

		for (const link of plan.links) {
			if (!link.path || link.secret) continue;
			for (let k = 5; k < link.path.length - 3; k += 9) {
				const [x, y, z, dir] = link.path[k];
				if (link.path.slice(k - 3, k + 4).some((c) => c[3] !== dir || c[1] !== y)) continue;
				const side = (k / 9) % 2 < 1 ? 1 : -1;
				const [ax, az] = D.DIRS[(dir + 1) % 4];
				const wx = x + ax * 2 * side, wz = z + az * 2 * side;
				if (mode === 'embed' && B.opaque(world.get(wx, y + 1, wz)) && !world.areaAt(wx, y + 1, wz)) world.set(wx, y + 1, wz, id);
				else if (mode === 'hang' && world.get(x, y + 4, z) > 1) world.set(x, y + 3, z, id, 1);
				else if (world.get(wx, y + 1, wz) > 1 && !world.areaAt(wx, y + 1, wz)) world.set(wx, y + 1, wz, theme.nicheLight ?? (id === 'campfire' || id === 'torch' || id === 'open_eyeblossom' ? 'jack_o_lantern' : 'glowstone'));
				else if (world.sky === 'open' && world.get(x + ax * side, y - 1, z + az * side) > 1 && world.get(x + ax * side, y, z + az * side) === B.AIR && k % 2) world.set(x + ax * side, y, z + az * side, id === 'end_rod' ? 'end_rod' : 'lantern');
			}
		}
	}

	/** Janelas gradeadas para o vão central, para enxergar o caminho antes de chegar nele. */
	function openWindows(world) {
		if (!world.plan.voids.length) return;
		for (const room of world.plan.rooms) {
			if (room.secret) continue;
			world.eachColumn(room, 1, (dx, dz) => {
				if (D.insideRoom(room, dx, dz)) return;
				const x = room.x + dx, z = room.z + dz;
				for (const [a, b] of D.DIRS) {
					if (!D.insideRoom(room, dx + a, dz + b)) continue;
					const y = room.y + 1;
					if (world.areaAt(x - a, y, z - b) !== D.VOID_AREA || world.areaAt(x, y, z)) continue;
					if ((x + z) % 3) {
						world.set(x, y, z, 'iron_bars', a ? 1 : 0);
						world.set(x, y + 1, z, 'iron_bars', a ? 1 : 0);
					}
				}
			});
		}
	}

	D.dressWorld = function (world, rng) {
		const { plan, theme } = world;
		const stages = plan.rooms.filter((room) => !room.wild).map((room) => new Stage(world, room, rng.fork(`sala${room.id}`)));
		for (const s of stages) {
			if (!s.room.secret) floorPattern(s, theme);
			D.placeProps(world, s);
			relief(s, theme);
		}
		openWindows(world);
		placeLights(world, stages);
		for (const s of stages) {
			if (s.room.secret) continue;
			const budget = { S: 2, M: 3, L: 4, B: 3 }[s.room.size];
			let options = theme.decor.slice();
			for (let k = 0; k < budget && options.length; k++) {
				const pick = s.rng.weighted(options.map((d) => [d, d[1]]));
				options = options.filter((d) => d !== pick);
				if (s.room.kind === 'blocos' && !['plants', 'hanging', 'webs', 'chains'].includes(pick[0])) continue;
				stamps[pick[0]](s, theme, pick[2]);
			}
		}
		world.stages = null;
	};
})();
