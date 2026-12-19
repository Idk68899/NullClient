package dev.nullclient.module.modules;

import dev.nullclient.module.Module;
import dev.nullclient.module.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;

/** Sprints whenever you move forward. */
public final class AutoSprint extends Module {
    private final Setting sneaking = add(Setting.bool("while-sneaking", "Sprint while sneaking", false));

    public AutoSprint() {
        super("auto-sprint", "AutoSprint", Category.MOVEMENT, "Sprints whenever you walk forward.");
    }

    @Override
    public Input modifyInput(Input in, LocalPlayer p) {
        if (!in.forward() || in.backward() || in.sprint()) {
            return in;
        }
        if (in.shift() && !sneaking.on()) {
            return in;
        }
        if (p.isUsingItem() || p.getFoodData().getFoodLevel() <= 6) {
            return in;
        }
        return new Input(in.forward(), in.backward(), in.left(), in.right(), in.jump(), in.shift(), true);
    }
}
