package dev.servidorsurvival.site;

import java.util.UUID;

record PlayerOnMap(UUID uuid, String name, boolean foreign, Position position, Rotation rotation) {
	record Position(double x, double y, double z) {
	}

	record Rotation(float pitch, float yaw, float roll) {
	}
}
