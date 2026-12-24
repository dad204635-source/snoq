package snowmenu;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;

public class SnowMenuClient implements ClientModInitializer {
    private final SnowWorld world = new SnowWorld();

    @Override
    public void onInitializeClient() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof PauseScreen || screen instanceof TitleScreen)) return;
            world.opened();
            ScreenEvents.afterRender(screen).register((s, g, mouseX, mouseY, delta) -> {
                world.update(Screens.getButtons(s), s.width, s.height, mouseX, mouseY);
                world.draw(g);
            });
            ScreenEvents.remove(screen).register(s -> world.save());
            // клик по снегу или кому не должен нажимать кнопку под ним
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> !world.touches(click.x(), click.y()));
        });
    }
}
