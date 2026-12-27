package com.manhuntai.util;

import net.minecraft.command.permission.Permission;
import net.minecraft.command.permission.PermissionLevel;
import net.minecraft.command.permission.PermissionPredicate;
import net.minecraft.command.permission.PermissionSource;

/**
 * Minecraft 1.21.9+ replaced numeric permission levels ("hasPermissionLevel(int)")
 * with the PermissionSource / PermissionPredicate API. This helper keeps the old
 * "operator level 2" behaviour (gamemaster / op level 2+).
 */
public final class ManhuntPermissions {
    private static final Permission OP_LEVEL_2 = new Permission.Level(PermissionLevel.fromLevel(2));

    private ManhuntPermissions() {}

    public static boolean isOperator(PermissionSource source) {
        return isOperator(source.getPermissions());
    }

    public static boolean isOperator(PermissionPredicate permissions) {
        return permissions.hasPermission(OP_LEVEL_2);
    }
}
