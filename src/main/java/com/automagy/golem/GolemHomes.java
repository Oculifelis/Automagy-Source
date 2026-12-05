package com.automagy.golem;

import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/** The golem calls the overseer and the congregatrix need, kept in one place because they differ between versions. */
public final class GolemHomes {
    private GolemHomes() {
    }

    /** No job, not following its owner, not fighting and not held by a fetter. */
    public static boolean idle(EntityThaumaturgeGolem golem) {
        return golem.activeJob() == null && !golem.isTrailingOwner() && !golem.isInCombat() && !golem.isFettered();
    }

    public static boolean free(EntityThaumaturgeGolem golem) {
        return !golem.isTrailingOwner() && !golem.isInCombat() && !golem.isFettered();
    }

    public static @Nullable BlockPos home(EntityThaumaturgeGolem golem) {
        return golem.hasHome() ? golem.getHomePosition() : null;
    }

    /** Moves the golem's home, keeping its radius; null clears it. */
    public static void setHome(EntityThaumaturgeGolem golem, @Nullable BlockPos pos) {
        if (pos == null) {
            golem.clearHome();
        } else {
            golem.setHomeTo(pos, Math.max(4, golem.getHomeRadius()));
        }
    }
}
