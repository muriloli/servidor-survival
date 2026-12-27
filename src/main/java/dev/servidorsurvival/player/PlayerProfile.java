package dev.servidorsurvival.player;

import java.util.UUID;

public record PlayerProfile(UUID uuid, String name, long balance) {
}
