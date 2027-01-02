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
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public class VenomClient implements ClientModInitializer {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final String[] MODULES = {"FPS", "CPS", "Armor HUD", "Keystrokes", "Ping", "Coordinates", "Saturation", "Potion Effects", "Death Info", "Toggle Sprint", "Zoom"};
    // szerokość, wysokość i domyślne położenie każdego modułu (x = -1 oznacza prawą krawędź)
    private static final int[][] BOX = {{64, 14, 6, 6}, {76, 14, 6, 23}, {92, 72, 6, 40}, {64, 86, -1, 6}, {64, 14, 6, 117}, {150, 14, 6, 134}, {80, 14, 6, 151}, {120, 70, -1, 98}, {150, 14, 6, 168}};
    private static final Properties CONFIG = new Properties();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("venomclient.properties");
    private static final Deque<Long> LEFT = new ArrayDeque<>(), RIGHT = new ArrayDeque<>();
    private static boolean leftWas, rightWas, shiftWas, deadWas, sprinting;
    private static Integer normalFov;

    @Override
    public void onInitializeClient() {
        try (Reader r = Files.newBufferedReader(FILE)) { CONFIG.load(r); } catch (IOException ignored) { }
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("venomclient", "hud"), VenomClient::render);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            boolean shift = InputConstants.isKeyDown(mc.getWindow(), InputConstants.KEY_RSHIFT);
            if (shift && !shiftWas && mc.screen == null) mc.setScreen(new Menu());
            shiftWas = shift;
            if (mc.player == null) return;

            boolean dead = mc.player.isDeadOrDying();
            if (dead && !deadWas) {
                CONFIG.setProperty("lastDeath", mc.player.getBlockX() + " " + mc.player.getBlockY() + " " + mc.player.getBlockZ());
                save();
            }
            deadWas = dead;

            if (on("Toggle Sprint")) {
                if (mc.screen == null && !mc.options.keySprint.isDown()) mc.options.keySprint.setDown(true);
                sprinting = true;
            } else if (sprinting) {
                mc.options.keySprint.setDown(false);
                sprinting = false;
            }

            // zoom pod klawiszem C (gra pozwala zejść do FOV 30)
            boolean zoom = on("Zoom") && mc.screen == null && InputConstants.isKeyDown(mc.getWindow(), InputConstants.KEY_C);
            if (zoom && normalFov == null) {
                normalFov = mc.options.fov().get();
                mc.options.fov().set(30);
            } else if (!zoom && normalFov != null) {
                mc.options.fov().set(normalFov);
                normalFov = null;
            }
        });
    }

    private static boolean on(String module) {
        return Boolean.parseBoolean(CONFIG.getProperty(module, module.equals("Toggle Sprint") ? "false" : "true"));
    }

    private static void save() {
        try (Writer w = Files.newBufferedWriter(FILE)) { CONFIG.store(w, "Venom Client"); } catch (IOException ignored) { }
    }

    private static float number(String key, float fallback) {
        try { return Float.parseFloat(CONFIG.getProperty(key, "")); } catch (NumberFormatException e) { return fallback; }
    }

    private static float scale(int i) { return number(MODULES[i] + ".scale", 1f); }

    private static int posX(int i, int screenWidth) {
        float fallback = BOX[i][2] < 0 ? screenWidth - BOX[i][0] * scale(i) - 6 : BOX[i][2];
        return (int) Math.max(0, Math.min(number(MODULES[i] + ".x", fallback), screenWidth - BOX[i][0] * scale(i)));
    }

    private static int posY(int i, int screenHeight) {
        return (int) Math.max(0, Math.min(number(MODULES[i] + ".y", BOX[i][3]), screenHeight - BOX[i][1] * scale(i)));
    }

    private static int clicks(Deque<Long> list, boolean down, boolean was) {
        long now = System.currentTimeMillis();
        if (down && !was) list.add(now);
        while (!list.isEmpty() && now - list.peekFirst() > 1000) list.removeFirst();
        return list.size();
    }

    private static final int RED = 0xFFC90025, WHITE = 0xFFFFFFFF, GREY = 0xFF9296A1, DARK = 0xB008090C;

    private static void panel(GuiGraphics g, int x, int y, int w, int h, boolean accent) {
        g.fill(x, y, x + w, y + h, DARK);
        if (accent) g.fill(x, y, x + 2, y + h, RED);
    }

    private static void stat(GuiGraphics g, Minecraft mc, String label, String value, int w) {
        panel(g, 0, 0, w, 14, true);
        g.drawString(mc.font, label, 6, 3, RED);
        g.drawString(mc.font, value, 10 + mc.font.width(label), 3, WHITE);
    }

    private static void key(GuiGraphics g, String label, KeyMapping key, int x, int y, int w) {
        g.fill(x, y, x + w, y + 20, key.isDown() ? 0xE6C90025 : DARK);
        g.fill(x, y + 19, x + w, y + 20, RED);
        g.drawCenteredString(Minecraft.getInstance().font, label, x + w / 2, y + 6, WHITE);
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        boolean l = mc.options.keyAttack.isDown(), r = mc.options.keyUse.isDown();
        int lcps = clicks(LEFT, l, leftWas), rcps = clicks(RIGHT, r, rightWas);
        leftWas = l;
        rightWas = r;

        for (int i = 0; i < BOX.length; i++) {
            if (!on(MODULES[i])) continue;
            g.pose().pushMatrix();
            g.pose().translate(posX(i, g.guiWidth()), posY(i, g.guiHeight()));
            g.pose().scale(scale(i), scale(i));
            if (i == 0) stat(g, mc, "FPS", String.valueOf(mc.getFps()), BOX[0][0]);
            if (i == 1) stat(g, mc, "CPS", lcps + " | " + rcps, BOX[1][0]);
            if (i == 2) armor(g, mc);
            if (i == 3) {
                key(g, "W", mc.options.keyUp, 22, 0, 20);
                key(g, "A", mc.options.keyLeft, 0, 22, 20);
                key(g, "S", mc.options.keyDown, 22, 22, 20);
                key(g, "D", mc.options.keyRight, 44, 22, 20);
                key(g, "LPM", mc.options.keyAttack, 0, 44, 31);
                key(g, "PPM", mc.options.keyUse, 33, 44, 31);
                key(g, "SPACJA", mc.options.keyJump, 0, 66, 64);
            }
            if (i == 4 && mc.getConnection() != null) {
                var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
                if (info != null) stat(g, mc, "PING", info.getLatency() + " ms", BOX[4][0]);
            }
            if (i == 5) stat(g, mc, "XYZ", mc.player.getBlockX() + " " + mc.player.getBlockY() + " " + mc.player.getBlockZ()
                    + " " + mc.player.getDirection().getName(), BOX[5][0]);
            if (i == 6) stat(g, mc, "SAT", String.format("%.1f", mc.player.getFoodData().getSaturationLevel()), BOX[6][0]);
            if (i == 7) {
                int y = 0;
                for (var effect : mc.player.getActiveEffects()) {
                    if (y >= 70) break;
                    int sec = effect.getDuration() / 20;
                    String time = effect.isInfiniteDuration() ? "∞" : sec / 60 + ":" + String.format("%02d", sec % 60);
                    String name = effect.getEffect().value().getDisplayName().getString() + " " + (effect.getAmplifier() + 1);
                    panel(g, 0, y, 120, 13, true);
                    g.drawString(mc.font, mc.font.plainSubstrByWidth(name, 82), 6, y + 3, WHITE);
                    g.drawString(mc.font, time, 116 - mc.font.width(time), y + 3, RED);
                    y += 14;
                }
            }
            if (i == 8 && CONFIG.containsKey("lastDeath")) stat(g, mc, "ŚMIERĆ", CONFIG.getProperty("lastDeath"), BOX[8][0]);
            g.pose().popMatrix();
        }
    }

    private static void armor(GuiGraphics g, Minecraft mc) {
        int y = 0;
        for (EquipmentSlot slot : ARMOR) {
            ItemStack item = mc.player.getItemBySlot(slot);
            if (item.isEmpty()) continue;
            panel(g, 0, y, 92, 17, true);
            g.renderItem(item, 4, y);
            if (item.isDamageableItem()) {
                int left = item.getMaxDamage() - item.getDamageValue();
                int percent = left * 100 / item.getMaxDamage();
                int color = percent > 50 ? 0xFF3DDC84 : percent > 25 ? 0xFFFFC233 : 0xFFFF3344;
                g.drawString(mc.font, String.valueOf(left), 24, y + 3, WHITE);
                String text = percent + "%";
                g.drawString(mc.font, text, 88 - mc.font.width(text), y + 3, color);
                g.fill(24, y + 13, 88, y + 15, 0xFF2A2E39);
                g.fill(24, y + 13, 24 + 64 * percent / 100, y + 15, color);
            }
            y += 18;
        }
    }

    private static class Menu extends Screen {
        Menu() { super(Component.literal("Venom Client")); }

        private static final int EDIT = MODULES.length, DONE = MODULES.length + 1;

        private int tileX(int i) { return width / 2 - 154 + (i % 3) * 104; }
        private int tileY(int i) { return height / 2 - 72 + (i / 3) * 32; }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            for (int i = 0; i <= DONE; i++) {
                int x = tileX(i), y = tileY(i);
                if (event.x() < x || event.x() >= x + 100 || event.y() < y || event.y() >= y + 28) continue;
                if (i < EDIT) {
                    CONFIG.setProperty(MODULES[i], String.valueOf(!on(MODULES[i])));
                    save();
                } else if (i == EDIT) Minecraft.getInstance().setScreen(new Editor());
                else onClose();
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
            super.render(g, mouseX, mouseY, delta);
            int left = width / 2 - 164, top = height / 2 - 100;
            g.fill(left, top, left + 328, top + 196, 0xE608090C);
            g.fill(left, top, left + 328, top + 2, RED);
            g.drawCenteredString(font, "VENOM CLIENT · by MoxelPL", width / 2, top + 11, WHITE);
            for (int i = 0; i <= DONE; i++) {
                int x = tileX(i), y = tileY(i);
                boolean hover = mouseX >= x && mouseX < x + 100 && mouseY >= y && mouseY < y + 28;
                boolean active = i < EDIT && on(MODULES[i]);
                g.fill(x, y, x + 100, y + 28, hover ? 0xFF2A2E39 : 0xFF171A21);
                if (active) g.fill(x, y + 26, x + 100, y + 28, RED);
                String name = i < EDIT ? MODULES[i] : i == EDIT ? "Edytuj HUD" : "Gotowe";
                g.drawCenteredString(font, name, x + 50, y + 10, active ? WHITE : i < EDIT ? GREY : RED);
            }
        }

        @Override
        public boolean isPauseScreen() { return false; }
    }

    private static class Editor extends Screen {
        private int dragged = -1;
        private double offsetX, offsetY;

        Editor() { super(Component.literal("Edytor HUD")); }

        @Override
        protected void init() {
            addRenderableWidget(Button.builder(Component.literal("Reset pozycji"), b -> {
                for (String m : MODULES) { CONFIG.remove(m + ".x"); CONFIG.remove(m + ".y"); CONFIG.remove(m + ".scale"); }
                save();
            }).bounds(width / 2 - 105, height - 60, 100, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Gotowe"), b -> onClose()).bounds(width / 2 + 5, height - 60, 100, 20).build());
        }

        private int at(double x, double y) {
            for (int i = BOX.length - 1; i >= 0; i--) {
                int px = posX(i, width), py = posY(i, height);
                if (on(MODULES[i]) && x >= px && y >= py && x < px + BOX[i][0] * scale(i) && y < py + BOX[i][1] * scale(i)) return i;
            }
            return -1;
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (super.mouseClicked(event, doubleClick)) return true;
            dragged = at(event.x(), event.y());
            if (dragged < 0) return false;
            offsetX = event.x() - posX(dragged, width);
            offsetY = event.y() - posY(dragged, height);
            return true;
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
            if (dragged < 0) return super.mouseDragged(event, dx, dy);
            CONFIG.setProperty(MODULES[dragged] + ".x", String.valueOf(event.x() - offsetX));
            CONFIG.setProperty(MODULES[dragged] + ".y", String.valueOf(event.y() - offsetY));
            return true;
        }

        @Override
        public boolean mouseReleased(MouseButtonEvent event) {
            if (dragged >= 0) save();
            dragged = -1;
            return super.mouseReleased(event);
        }

        @Override
        public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
            int i = at(x, y);
            if (i < 0) return false;
            float next = Math.max(0.5f, Math.min(3f, scale(i) + (float) Math.signum(scrollY) * 0.1f));
            CONFIG.setProperty(MODULES[i] + ".scale", String.valueOf(next));
            save();
            return true;
        }

        // bez rozmycia, żeby było widać HUD
        @Override
        public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) { }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
            super.render(g, mouseX, mouseY, delta);
            for (int i = 0; i < BOX.length; i++) {
                if (!on(MODULES[i])) continue;
                int x = posX(i, width), y = posY(i, height);
                int r = x + (int) (BOX[i][0] * scale(i)), b = y + (int) (BOX[i][1] * scale(i));
                g.fill(x - 1, y - 1, r + 1, y, 0xFFC90025);
                g.fill(x - 1, b, r + 1, b + 1, 0xFFC90025);
                g.fill(x - 1, y, x, b, 0xFFC90025);
                g.fill(r, y, r + 1, b, 0xFFC90025);
            }
            g.drawCenteredString(font, "Przeciągnij myszką. Kółko zmienia rozmiar.", width / 2, height - 80, 0xFFFFFFFF);
        }

        @Override
        public boolean isPauseScreen() { return false; }
    }
}
