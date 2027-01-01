package pl.moxel.venom;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public class VenomClient implements ClientModInitializer {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    @Override
    public void onInitializeClient() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("venomclient", "hud"), VenomClient::render);
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        g.drawString(mc.font, "VENOM | FPS: " + mc.getFps(), 6, 6, 0xFFFFFFFF);
        int y = 20;
        for (EquipmentSlot slot : ARMOR) {
            ItemStack item = mc.player.getItemBySlot(slot);
            if (item.isEmpty()) continue;
            g.renderItem(item, 6, y);
            if (item.isDamageableItem()) {
                int left = item.getMaxDamage() - item.getDamageValue();
                int percent = left * 100 / item.getMaxDamage();
                int color = percent > 25 ? 0xFFFFFFFF : 0xFFFF3344;
                g.drawString(mc.font, left + " (" + percent + "%)", 26, y + 4, color);
            }
            y += 18;
        }
    }
}
