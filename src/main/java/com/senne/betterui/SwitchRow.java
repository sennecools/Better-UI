package com.senne.betterui;

import java.util.function.BooleanSupplier;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** A row that turns something on or off and tells the narrator which; each kind of row draws itself, with {@link Ui#toggle}. */
abstract class SwitchRow extends SettingButton {
    private final BooleanSupplier on;
    private final Runnable press;

    SwitchRow(HubLayout.Rect area, Component name, Component description, BooleanSupplier on, Runnable press) {
        super(area, name, description);
        this.on = on;
        this.press = press;
        explainWhenLow();
    }

    @Override
    public void onPress() {
        press.run();
    }

    @Override
    Component narratedState() {
        return CommonComponents.optionStatus(getMessage(), on.getAsBoolean());
    }
}
