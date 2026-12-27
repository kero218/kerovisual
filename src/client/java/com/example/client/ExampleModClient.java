package com.example.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public class ExampleModClient implements ClientModInitializer {
	static final String[] NAMES = {"Логотип", "FPS", "Координаты", "KeyStrokes",
			"Броня", "Эффекты", "TargetHUD", "Таймер"};
	static final boolean[] ON = {true, true, true, true, true, true, true, true};
	static final long START = System.currentTimeMillis();
	static final int ACCENT = 0xFF9747FF, WHITE = 0xFFFFFFFF, BG = 0x90101018;

	@Override
	public void onInitializeClient() {
		load();
		KeyMapping key = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"KeroVisual Menu", InputConstants.Type.KEYSYM,
				InputConstants.KEY_RSHIFT, KeyMapping.Category.MISC));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (key.consumeClick()) client.gui.setScreen(new Menu());
		});
		HudElementRegistry.addLast(
				Identifier.fromNamespaceAndPath("modid", "hud"),
				(g, delta) -> draw(g));
	}

	static void panel(GuiGraphicsExtractor g, String text, int x, int y) {
		Minecraft mc = Minecraft.getInstance();
		g.fill(x, y, x + mc.font.width(text) + 10, y + 14, BG);
		g.fill(x, y, x + 2, y + 14, ACCENT);
		g.text(mc.font, text, x + 6, y + 3, WHITE);
	}

	static void keyBox(GuiGraphicsExtractor g, String text, KeyMapping k, int x, int y, int w) {
		Minecraft mc = Minecraft.getInstance();
		g.fill(x, y, x + w, y + 18, k.isDown() ? ACCENT : BG);
		g.text(mc.font, text, x + (w - mc.font.width(text)) / 2, y + 5, WHITE);
	}

	static void draw(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		int y = 5;
		if (ON[0]) { panel(g, "KeroVisual 26.2", 5, y); y += 17; }
		if (ON[1]) { panel(g, "FPS: " + mc.getFps(), 5, y); y += 17; }
		if (ON[2]) {
			panel(g, "XYZ: " + mc.player.getBlockX() + " " + mc.player.getBlockY()
					+ " " + mc.player.getBlockZ(), 5, y);
			y += 17;
		}
		if (ON[7]) {
			long s = (System.currentTimeMillis() - START) / 1000;
			panel(g, String.format("Время: %d:%02d", s / 60, s % 60), 5, y);
			y += 17;
		}
		if (ON[3]) {
			keyBox(g, "W", mc.options.keyUp, 25, y, 18);
			keyBox(g, "A", mc.options.keyLeft, 5, y + 20, 18);
			keyBox(g, "S", mc.options.keyDown, 25, y + 20, 18);
			keyBox(g, "D", mc.options.keyRight, 45, y + 20, 18);
			keyBox(g, "SPACE", mc.options.keyJump, 5, y + 40, 58);
			keyBox(g, "ЛКМ", mc.options.keyAttack, 5, y + 60, 28);
			keyBox(g, "ПКМ", mc.options.keyUse, 35, y + 60, 28);
		}
		if (ON[4]) {
			int x = g.guiWidth() / 2 + 95;
			for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD,
					EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				ItemStack stack = mc.player.getItemBySlot(slot);
				if (stack.isEmpty()) continue;
				g.item(stack, x, g.guiHeight() - 20);
				g.itemDecorations(mc.font, stack, x, g.guiHeight() - 20);
				x += 18;
			}
		}
		if (ON[5]) {
			int ey = 40;
			for (MobEffectInstance e : mc.player.getActiveEffects()) {
				int sec = e.getDuration() / 20;
				String time = e.isInfiniteDuration() ? "∞" : String.format("%d:%02d", sec / 60, sec % 60);
				String text = e.getEffect().value().getDisplayName().getString()
						+ " " + (e.getAmplifier() + 1) + "  " + time;
				panel(g, text, g.guiWidth() - mc.font.width(text) - 15, ey);
				ey += 17;
			}
		}
		if (ON[6] && mc.hitResult instanceof EntityHitResult hit
				&& hit.getEntity() instanceof LivingEntity t) {
			int x = g.guiWidth() / 2 + 20, ty = g.guiHeight() / 2 + 10;
			g.fill(x, ty, x + 120, ty + 34, BG);
			g.text(mc.font, t.getName().getString(), x + 5, ty + 4, WHITE);
			g.text(mc.font, "HP " + Math.round(t.getHealth()) + "  Броня " + t.getArmorValue(),
					x + 5, ty + 15, WHITE);
			float part = Math.min(1f, t.getHealth() / t.getMaxHealth());
			g.fill(x + 5, ty + 27, x + 5 + (int) (110 * part), ty + 30, ACCENT);
		}
	}

	static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("kerovisual.properties");
	}

	static void load() {
		try (var in = Files.newInputStream(file())) {
			Properties p = new Properties();
			p.load(in);
			for (int i = 0; i < ON.length; i++) {
				ON[i] = Boolean.parseBoolean(p.getProperty("m" + i, "true"));
			}
		} catch (Exception ignored) {
		}
	}

	static void save() {
		try (var out = Files.newOutputStream(file())) {
			Properties p = new Properties();
			for (int i = 0; i < ON.length; i++) p.setProperty("m" + i, "" + ON[i]);
			p.store(out, "KeroVisual");
		} catch (Exception ignored) {
		}
	}

	static class Menu extends Screen {
		Menu() {
			super(Component.literal("KeroVisual"));
		}

		@Override
		protected void init() {
			for (int i = 0; i < NAMES.length; i++) {
				final int n = i;
				addRenderableWidget(Button.builder(label(n), b -> {
					ON[n] = !ON[n];
					save();
					b.setMessage(label(n));
				}).bounds(width / 2 - 155 + (i % 2) * 160, height / 2 - 48 + (i / 2) * 24,
						150, 20).build());
			}
		}

		static Component label(int i) {
			return Component.literal((ON[i] ? "§a● " : "§7○ ") + NAMES[i]);
		}

		@Override
		public boolean isPauseScreen() {
			return false;
		}
	}
}
