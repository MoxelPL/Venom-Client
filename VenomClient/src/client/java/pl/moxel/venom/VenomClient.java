package pl.moxel.venom;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public class VenomClient implements ClientModInitializer {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final String[] MODULES = {"FPS", "Armor HUD", "CPS", "Keystrokes"};
    private static final Properties CONFIG = new Properties();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("venomclient.properties");
    private static final Deque<Long> LEFT = new ArrayDeque<>(), RIGHT = new ArrayDeque<>();
    private static boolean leftWas, rightWas, shiftWas;

    @Override
    public void onInitializeClient() {
        try (Reader r = Files.newBufferedReader(FILE)) { CONFIG.load(r); } catch (IOException ignored) { }
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("venomclient", "hud"), VenomClient::render);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean shift = InputConstants.isKeyDown(mc.getWindow(), InputConstants.KEY_RSHIFT);
            if (shift && !shiftWas && mc.screen == null) mc.setScreen(new Menu());
            shiftWas = shift;
        });
    }

    private static boolean on(String module) {
        return Boolean.parseBoolean(CONFIG.getProperty(module, "true"));
    }

    private static int clicks(Deque<Long> list, boolean down, boolean was) {
        long now = System.currentTimeMillis();
        if (down && !was) list.add(now);
        while (!list.isEmpty() && now - list.peekFirst() > 1000) list.removeFirst();
        return list.size();
    }

    private static void key(GuiGraphics g, String label, KeyMapping key, int x, int y, int w) {
        g.fill(x, y, x + w, y + 20, key.isDown() ? 0xCCC90025 : 0x88000000);
        g.drawCenteredString(Minecraft.getInstance().font, label, x + w / 2, y + 6, 0xFFFFFFFF);
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        boolean l = mc.options.keyAttack.isDown(), r = mc.options.keyUse.isDown();
        int lcps = clicks(LEFT, l, leftWas), rcps = clicks(RIGHT, r, rightWas);
        leftWas = l;
        rightWas = r;

        int y = 6;
        if (on("FPS")) { g.drawString(mc.font, "VENOM | FPS: " + mc.getFps(), 6, y, 0xFFFFFFFF); y += 12; }
        if (on("CPS")) { g.drawString(mc.font, "CPS: " + lcps + " | " + rcps, 6, y, 0xFFFFFFFF); y += 14; }

        if (on("Armor HUD")) {
            for (EquipmentSlot slot : ARMOR) {
                ItemStack item = mc.player.getItemBySlot(slot);
                if (item.isEmpty()) continue;
                g.renderItem(item, 6, y);
                if (item.isDamageableItem()) {
                    int left = item.getMaxDamage() - item.getDamageValue();
                    int percent = left * 100 / item.getMaxDamage();
                    g.drawString(mc.font, left + " (" + percent + "%)", 26, y + 4, percent > 25 ? 0xFFFFFFFF : 0xFFFF3344);
                }
                y += 18;
            }
        }

        if (on("Keystrokes")) {
            int x = g.guiWidth() - 70;
            key(g, "W", mc.options.keyUp, x + 22, 6, 20);
            key(g, "A", mc.options.keyLeft, x, 28, 20);
            key(g, "S", mc.options.keyDown, x + 22, 28, 20);
            key(g, "D", mc.options.keyRight, x + 44, 28, 20);
            key(g, "LPM", mc.options.keyAttack, x, 50, 31);
            key(g, "PPM", mc.options.keyUse, x + 33, 50, 31);
            key(g, "SPACJA", mc.options.keyJump, x, 72, 64);
        }
    }

    private static class Menu extends Screen {
        Menu() { super(Component.literal("Venom Client")); }

        @Override
        protected void init() {
            int y = height / 2 - 55;
            for (String module : MODULES) {
                addRenderableWidget(Button.builder(text(module), button -> {
                    CONFIG.setProperty(module, String.valueOf(!on(module)));
                    try (Writer w = Files.newBufferedWriter(FILE)) { CONFIG.store(w, "Venom Client"); } catch (IOException ignored) { }
                    button.setMessage(text(module));
                }).bounds(width / 2 - 75, y, 150, 20).build());
                y += 24;
            }
            addRenderableWidget(Button.builder(Component.literal("Gotowe"), b -> onClose()).bounds(width / 2 - 75, y + 8, 150, 20).build());
        }

        private static Component text(String module) {
            return Component.literal(module + (on(module) ? ": WŁ." : ": WYŁ."));
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
            super.render(g, mouseX, mouseY, delta);
            g.drawCenteredString(font, "VENOM CLIENT", width / 2, height / 2 - 75, 0xFFC90025);
        }

        @Override
        public boolean isPauseScreen() { return false; }
    }
}
