package com.automagy.golem;

import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/** The golem calls the overseer and the congregatrix need, kept in one place because they differ between versions. */
public final class GolemHomes {
    private GolemHomes() {
    }

    /** No job, not following its owner, not fighting and not held by a fetter. */
    public static boolean idle(EntityThaumaturgeGolem golem) {
        return golem.getTask() == null && !golem.isFollowingOwner() && !golem.isFighting() && !golem.isFettered();
    }

    public static boolean free(EntityThaumaturgeGolem golem) {
        return !golem.isFollowingOwner() && !golem.isFighting() && !golem.isFettered();
    }

    public static @Nullable BlockPos home(EntityThaumaturgeGolem golem) {
        return golem.hasRestriction() ? golem.getRestrictCenter() : null;
    }

    /** Moves the golem's home, keeping its radius; null clears it. */
    public static void setHome(EntityThaumaturgeGolem golem, @Nullable BlockPos pos) {
        if (pos == null) {
            golem.clearRestriction();
        } else {
            golem.restrictTo(pos, Math.max(4, (int) golem.getRestrictRadius()));
        }
    }
}
