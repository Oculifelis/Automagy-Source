package com.automagy.golem;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The turn a block model standing on its foot gets when it is stuck to another face: the same turn as the blockstate's
 * x and y rotations, so shapes and renderers line up with the baked model. FACING points away from the face it is on.
 */
public final class ModelFacing {
    private ModelFacing() {
    }

    /** A model point in pixels (0 to 16, the foot at y 0) to the block, in pixels. */
    public static Vec3 map(Direction facing, double x, double y, double z) {
        return switch (facing) {
            case UP -> new Vec3(x, y, z);
            case DOWN -> new Vec3(16 - x, 16 - y, z);
            case NORTH -> new Vec3(x, z, 16 - y);
            case SOUTH -> new Vec3(16 - x, z, y);
            case EAST -> new Vec3(y, z, x);
            case WEST -> new Vec3(16 - y, z, 16 - x);
        };
    }

    /** Blockstate rotations for the facing, in degrees: x, then y. */
    public static int rotX(Direction facing) {
        return switch (facing) {
            case UP -> 0;
            case DOWN -> 180;
            default -> 90;
        };
    }

    public static int rotY(Direction facing) {
        return switch (facing) {
            case DOWN, SOUTH -> 180;
            case EAST -> 90;
            case WEST -> 270;
            default -> 0;
        };
    }

    /** A box of the upright model, in pixels, turned to the facing. */
    public static VoxelShape box(Direction facing, double x0, double y0, double z0, double x1, double y1, double z1) {
        Vec3 a = map(facing, x0, y0, z0), b = map(facing, x1, y1, z1);
        return Shapes.box(Math.min(a.x, b.x) / 16, Math.min(a.y, b.y) / 16, Math.min(a.z, b.z) / 16,
                Math.max(a.x, b.x) / 16, Math.max(a.y, b.y) / 16, Math.max(a.z, b.z) / 16);
    }
}
