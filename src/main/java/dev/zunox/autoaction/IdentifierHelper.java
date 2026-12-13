package dev.zunox.autoaction;

import net.minecraft.resources.Identifier;

final class IdentifierHelper {
    private IdentifierHelper() {}
    static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("autoaction", path);
    }
}
