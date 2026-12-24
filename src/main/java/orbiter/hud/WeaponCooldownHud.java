package orbiter.hud;

import orbiter.Orbiter;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

public class WeaponCooldownHud extends HudElement {
    public static final HudElementInfo<WeaponCooldownHud> INFO = new HudElementInfo<>(Orbiter.HUD_GROUP, "weapon-cooldown", "Shows current weapon attack cooldown in seconds.", WeaponCooldownHud::new);

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<String> readyText = sgGeneral.add(new StringSetting.Builder()
        .name("ready-text")
        .description("Component shown when weapon is ready to attack.")
        .defaultValue("Ready")
        .build()
    );

    private final Setting<String> cooldownFormat = sgGeneral.add(new StringSetting.Builder()
        .name("cooldown-format")
        .description("Format for the remaining seconds. Takes one decimal.")
        .defaultValue("%.2fs")
        .build()
    );

    private final Setting<SettingColor> textColor = sgGeneral.add(new ColorSetting.Builder()
        .name("color")
        .description("Component color while cooling down.")
        .defaultValue(new SettingColor(255, 255, 255, 255))
        .build()
    );

    private final Setting<SettingColor> readyColor = sgGeneral.add(new ColorSetting.Builder()
        .name("ready-color")
        .description("Color when cooldown is at 100%.")
        .defaultValue(new SettingColor(0, 255, 100, 255))
        .build()
    );

    private final Setting<Boolean> rainbow = sgGeneral.add(new BoolSetting.Builder()
        .name("rainbow")
        .description("Cycle text color through the rainbow.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> shadow = sgGeneral.add(new BoolSetting.Builder()
        .name("shadow")
        .description("Draw text shadow.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("scale")
        .description("Component scale.")
        .defaultValue(1.0)
        .min(0.5)
        .sliderRange(0.5, 3.0)
        .build()
    );

    public WeaponCooldownHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            setSize(0, 0);
            return;
        }

        float progress = player.getAttackStrengthScale(0.5f);
        float ticksRemaining = (1.0f - progress) * player.getCurrentItemAttackStrengthDelay();
        double seconds = ticksRemaining / 20.0;

        String text;
        if (progress >= 0.999f) {
            text = readyText.get();
        } else {
            String fmt = cooldownFormat.get();
            if (fmt == null || fmt.length() > 32 || !fmt.contains("%") || fmt.matches(".*%\\d{3,}.*")) fmt = "%.2fs";
            try {
                text = String.format(fmt, seconds);
            } catch (Exception e) {
                text = String.format("%.2fs", seconds);
            }
        }

        double s = scale.get();
        double w = renderer.textWidth(text, shadow.get(), s);
        double h = renderer.textHeight(shadow.get(), s);
        setSize(w, h);

        SettingColor color;
        if (rainbow.get()) {
            color = BaseServerInfoHud.rainbowColor();
        } else {
            color = (progress >= 0.999f) ? readyColor.get() : textColor.get();
        }
        renderer.text(text, x, y, color, shadow.get(), s);
    }

}
