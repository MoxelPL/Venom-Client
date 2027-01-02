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
import net.minecraft.client.gui.components.EditBox;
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

    private static final String[] COLOR_NAMES = {"Biały", "Czerwony", "Zielony", "Niebieski", "Żółty"};
    private static final int[] COLORS = {0xFFFFFFFF, 0xFFFF4055, 0xFF3DDC84, 0xFF4DA3FF, 0xFFFFC233};
    private static String current = "FPS"; // moduł, który jest właśnie rysowany

    private static boolean opt(String module, String option) {
        return !"false".equals(CONFIG.getProperty(module + "." + option));
    }

    private static int colorIndex(String module) { return Math.floorMod((int) number(module + ".color", 0), COLORS.length); }

    private static int color() { return COLORS[colorIndex(current)]; }

    private static String[] options(String module) {
        return switch (module) {
            case "Armor HUD" -> new String[]{"Tło", "Akcent", "Ikony", "Wytrzymałość", "Procenty", "Pasek"};
            case "Keystrokes" -> new String[]{"Tło", "Akcent", "Mysz", "Spacja"};
            case "CPS" -> new String[]{"Tło", "Akcent", "Nazwa", "Prawy przycisk"};
            case "Coordinates" -> new String[]{"Tło", "Akcent", "Nazwa", "Kierunek"};
            case "Potion Effects" -> new String[]{"Tło", "Akcent", "Czas", "Poziom"};
            case "Toggle Sprint", "Zoom" -> new String[]{};
            default -> new String[]{"Tło", "Akcent", "Nazwa"};
        };
    }

    private static void panel(GuiGraphics g, int x, int y, int w, int h, boolean accent) {
        if (opt(current, "Tło")) g.fill(x, y, x + w, y + h, DARK);
        if (accent && opt(current, "Akcent")) g.fill(x, y, x + 2, y + h, RED);
    }

    private static void stat(GuiGraphics g, Minecraft mc, String label, String value, int w) {
        panel(g, 0, 0, w, 14, true);
        boolean named = opt(current, "Nazwa");
        if (named) g.drawString(mc.font, label, 6, 3, RED);
        g.drawString(mc.font, value, named ? 10 + mc.font.width(label) : 6, 3, color());
    }

    private static void key(GuiGraphics g, String label, KeyMapping key, int x, int y, int w) {
        if (key.isDown() || opt(current, "Tło")) g.fill(x, y, x + w, y + 20, key.isDown() ? 0xE6C90025 : DARK);
        if (opt(current, "Akcent")) g.fill(x, y + 19, x + w, y + 20, RED);
        g.drawCenteredString(Minecraft.getInstance().font, label, x + w / 2, y + 6, color());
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
            current = MODULES[i];
            g.pose().pushMatrix();
            g.pose().translate(posX(i, g.guiWidth()), posY(i, g.guiHeight()));
            g.pose().scale(scale(i), scale(i));
            if (i == 0) stat(g, mc, "FPS", String.valueOf(mc.getFps()), BOX[0][0]);
            if (i == 1) stat(g, mc, "CPS", opt("CPS", "Prawy przycisk") ? lcps + " | " + rcps : String.valueOf(lcps), BOX[1][0]);
            if (i == 2) armor(g, mc);
            if (i == 3) {
                key(g, "W", mc.options.keyUp, 22, 0, 20);
                key(g, "A", mc.options.keyLeft, 0, 22, 20);
                key(g, "S", mc.options.keyDown, 22, 22, 20);
                key(g, "D", mc.options.keyRight, 44, 22, 20);
                if (opt(current, "Mysz")) {
                    key(g, "LPM", mc.options.keyAttack, 0, 44, 31);
                    key(g, "PPM", mc.options.keyUse, 33, 44, 31);
                }
                if (opt(current, "Spacja")) key(g, "SPACJA", mc.options.keyJump, 0, opt(current, "Mysz") ? 66 : 44, 64);
            }
            if (i == 4 && mc.getConnection() != null) {
                var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
                if (info != null) stat(g, mc, "PING", info.getLatency() + " ms", BOX[4][0]);
            }
            if (i == 5) stat(g, mc, "XYZ", mc.player.getBlockX() + " " + mc.player.getBlockY() + " " + mc.player.getBlockZ()
                    + (opt("Coordinates", "Kierunek") ? " " + mc.player.getDirection().getName() : ""), BOX[5][0]);
            if (i == 6) stat(g, mc, "SAT", String.format("%.1f", mc.player.getFoodData().getSaturationLevel()), BOX[6][0]);
            if (i == 7) {
                int y = 0;
                for (var effect : mc.player.getActiveEffects()) {
                    if (y >= 70) break;
                    int sec = effect.getDuration() / 20;
                    String time = effect.isInfiniteDuration() ? "∞" : sec / 60 + ":" + String.format("%02d", sec % 60);
                    String name = effect.getEffect().value().getDisplayName().getString()
                            + (opt(current, "Poziom") ? " " + (effect.getAmplifier() + 1) : "");
                    panel(g, 0, y, 120, 13, true);
                    g.drawString(mc.font, mc.font.plainSubstrByWidth(name, 82), 6, y + 3, color());
                    if (opt(current, "Czas")) g.drawString(mc.font, time, 116 - mc.font.width(time), y + 3, RED);
                    y += 14;
                }
            }
            if (i == 8 && CONFIG.containsKey("lastDeath")) stat(g, mc, "ŚMIERĆ", CONFIG.getProperty("lastDeath"), BOX[8][0]);
            g.pose().popMatrix();
        }
    }

    private static void armor(GuiGraphics g, Minecraft mc) {
        boolean durability = opt(current, "Wytrzymałość"), percents = opt(current, "Procenty"), bars = opt(current, "Pasek");
        int start = opt(current, "Ikony") ? 24 : 6;
        // szerokość liczona tylko z tego, co jest włączone
        int content = 0;
        for (EquipmentSlot slot : ARMOR) {
            ItemStack item = mc.player.getItemBySlot(slot);
            if (item.isEmpty() || !item.isDamageableItem()) continue;
            int left = item.getMaxDamage() - item.getDamageValue();
            int w = (durability ? mc.font.width(String.valueOf(left)) : 0) + (percents ? mc.font.width("100%") : 0)
                    + (durability && percents ? 8 : 0);
            content = Math.max(content, w);
        }
        if (bars) content = Math.max(content, 18);
        int width = content > 0 ? start + content + 4 : start;
        BOX[2][0] = width; // ramka w edytorze HUD ma tę samą szerokość

        int y = 0;
        for (EquipmentSlot slot : ARMOR) {
            ItemStack item = mc.player.getItemBySlot(slot);
            if (item.isEmpty()) continue;
            panel(g, 0, y, width, 17, true);
            if (opt(current, "Ikony")) g.renderItem(item, 4, y);
            if (item.isDamageableItem()) {
                int left = item.getMaxDamage() - item.getDamageValue();
                int percent = left * 100 / item.getMaxDamage();
                int bar = percent > 50 ? 0xFF3DDC84 : percent > 25 ? 0xFFFFC233 : 0xFFFF3344;
                int textY = bars ? y + 3 : y + 5;
                if (durability) g.drawString(mc.font, String.valueOf(left), start, textY, color());
                String text = percent + "%";
                if (percents) g.drawString(mc.font, text, start + content - mc.font.width(text), textY, bar);
                if (bars) {
                    g.fill(start, y + 13, start + content, y + 15, 0xFF2A2E39);
                    g.fill(start, y + 13, start + content * percent / 100, y + 15, bar);
                }
            }
            y += 18;
        }
    }

    private static class Menu extends Screen {
        private static final String[] TABS = {"Wszystkie", "HUD", "PvP", "♥ Ulubione"};
        private static final List<String> PVP = List.of("Armor HUD", "CPS", "Keystrokes", "Potion Effects", "Toggle Sprint", "Zoom", "Ping");
        private static int tab, scroll;
        private String query = "";

        Menu() { super(Component.literal("Venom Client")); }

        private int left() { return width / 2 - 165; }
        private int top() { return height / 2 - 115; }

        @Override
        protected void init() {
            EditBox search = new EditBox(font, left() + 216, top() + 26, 104, 16, Component.literal("Szukaj"));
            search.setHint(Component.literal("Szukaj..."));
            search.setValue(query);
            search.setResponder(text -> { query = text; scroll = 0; });
            addRenderableWidget(search);
        }

        private List<String> shown() {
            List<String> list = new ArrayList<>();
            for (int i = 0; i < MODULES.length; i++) {
                String m = MODULES[i];
                boolean inTab = tab == 0 || tab == 1 && i < BOX.length || tab == 2 && PVP.contains(m) || tab == 3 && favorite(m);
                if (inTab && m.toLowerCase().contains(query.toLowerCase())) list.add(m);
            }
            return list;
        }

        private static boolean favorite(String module) { return "true".equals(CONFIG.getProperty(module + ".fav")); }

        private static boolean inside(double x, double y, int bx, int by, int w, int h) {
            return x >= bx && x < bx + w && y >= by && y < by + h;
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            double mx = event.x(), my = event.y();
            if (inside(mx, my, left() + 310, top() + 5, 14, 14)) { onClose(); return true; }
            if (inside(mx, my, left() + 234, top() + 4, 70, 16)) { Minecraft.getInstance().setScreen(new Editor()); return true; }
            for (int t = 0; t < TABS.length; t++) {
                if (inside(mx, my, left() + 8 + t * 51, top() + 26, 49, 16)) { tab = t; scroll = 0; return true; }
            }
            List<String> list = shown();
            for (int i = scroll * 3; i < list.size() && i < scroll * 3 + 9; i++) {
                int n = i - scroll * 3, x = left() + 8 + (n % 3) * 106, y = top() + 48 + (n / 3) * 60;
                String m = list.get(i);
                if (!inside(mx, my, x, y, 102, 56)) continue;
                if (inside(mx, my, x + 86, y + 2, 14, 14)) CONFIG.setProperty(m + ".fav", String.valueOf(!favorite(m)));
                else if (inside(mx, my, x + 4, y + 36, 16, 16) && options(m).length > 0) {
                    Minecraft.getInstance().setScreen(new Settings(m));
                    return true;
                } else if (inside(mx, my, x + 24, y + 36, 74, 16)) CONFIG.setProperty(m, String.valueOf(!on(m)));
                save();
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }

        @Override
        public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
            int max = Math.max(0, (shown().size() + 2) / 3 - 3);
            scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
            return true;
        }

        private void box(GuiGraphics g, int x, int y, int w, int h, int color, String text, int textColor) {
            g.fill(x, y, x + w, y + h, color);
            g.drawCenteredString(font, text, x + w / 2, y + (h - 8) / 2, textColor);
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
            int l = left(), t = top();
            g.fill(l, t, l + 328, t + 230, 0xF008090C);
            g.fill(l, t, l + 328, t + 2, RED);
            g.drawString(font, "VENOM CLIENT", l + 8, t + 9, WHITE);
            box(g, l + 234, t + 4, 70, 16, 0xFF171A21, "Edytuj HUD", WHITE);
            box(g, l + 310, t + 5, 14, 14, RED, "x", WHITE);
            for (int i = 0; i < TABS.length; i++) {
                box(g, l + 8 + i * 51, t + 26, 49, 16, tab == i ? RED : 0xFF171A21, i == 3 ? "♥" : TABS[i], tab == i ? WHITE : GREY);
            }
            List<String> list = shown();
            for (int i = scroll * 3; i < list.size() && i < scroll * 3 + 9; i++) {
                int n = i - scroll * 3, x = l + 8 + (n % 3) * 106, y = t + 48 + (n / 3) * 60;
                String m = list.get(i);
                boolean active = on(m);
                g.fill(x, y, x + 102, y + 56, inside(mouseX, mouseY, x, y, 102, 56) ? 0xFF232732 : 0xFF14171E);
                g.drawString(font, font.plainSubstrByWidth(m, 82), x + 6, y + 6, active ? WHITE : GREY);
                g.drawString(font, "♥", x + 90, y + 6, favorite(m) ? RED : 0xFF474C58);
                g.drawCenteredString(font, m.substring(0, 1), x + 51, y + 21, active ? RED : GREY);
                if (options(m).length > 0) box(g, x + 4, y + 36, 16, 16, 0xFF2A2E39, "⚙", WHITE);
                box(g, x + 24, y + 36, 74, 16, active ? RED : 0xFF2A2E39, active ? "Włączony" : "Wyłączony", active ? WHITE : GREY);
            }
            if (list.isEmpty()) g.drawCenteredString(font, "Brak modułów", l + 164, t + 110, GREY);
            super.render(g, mouseX, mouseY, delta);
        }

        @Override
        public boolean isPauseScreen() { return false; }
    }

    private static class Settings extends Screen {
        private final String module;

        Settings(String module) {
            super(Component.literal(module));
            this.module = module;
        }

        // wiersze: opcje, kolor, reset, wróć
        private int rows() { return options(module).length + 3; }
        private int rowY(int i) { return height / 2 - rows() * 11 + i * 22; }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            String[] list = options(module);
            for (int i = 0; i < rows(); i++) {
                int y = rowY(i);
                if (event.x() < width / 2 - 90 || event.x() >= width / 2 + 90 || event.y() < y || event.y() >= y + 20) continue;
                if (i < list.length) CONFIG.setProperty(module + "." + list[i], String.valueOf(!opt(module, list[i])));
                else if (i == list.length) CONFIG.setProperty(module + ".color", String.valueOf((colorIndex(module) + 1) % COLORS.length));
                else if (i == list.length + 1) {
                    for (String o : list) CONFIG.remove(module + "." + o);
                    CONFIG.remove(module + ".color");
                } else Minecraft.getInstance().setScreen(new Menu());
                save();
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
            super.render(g, mouseX, mouseY, delta);
            String[] list = options(module);
            int top = rowY(0) - 28;
            g.fill(width / 2 - 100, top, width / 2 + 100, rowY(rows()) + 6, 0xE608090C);
            g.fill(width / 2 - 100, top, width / 2 + 100, top + 2, RED);
            g.drawCenteredString(font, module, width / 2, top + 11, WHITE);
            for (int i = 0; i < rows(); i++) {
                int y = rowY(i);
                boolean hover = mouseX >= width / 2 - 90 && mouseX < width / 2 + 90 && mouseY >= y && mouseY < y + 20;
                g.fill(width / 2 - 90, y, width / 2 + 90, y + 20, hover ? 0xFF2A2E39 : 0xFF171A21);
                if (i < list.length) {
                    boolean active = opt(module, list[i]);
                    g.drawString(font, list[i], width / 2 - 82, y + 6, WHITE);
                    String state = active ? "WŁ." : "WYŁ.";
                    g.drawString(font, state, width / 2 + 82 - font.width(state), y + 6, active ? RED : GREY);
                } else if (i == list.length) {
                    g.drawCenteredString(font, "Kolor tekstu: " + COLOR_NAMES[colorIndex(module)], width / 2, y + 6, COLORS[colorIndex(module)]);
                } else g.drawCenteredString(font, i == list.length + 1 ? "Przywróć domyślne" : "Wróć", width / 2, y + 6, WHITE);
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
