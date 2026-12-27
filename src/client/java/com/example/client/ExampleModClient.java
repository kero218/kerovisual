package com.example.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public class ExampleModClient implements ClientModInitializer {
	static class Mod {
		final int cat;
		final String id, name, desc;
		boolean on;

		Mod(int cat, String id, String name, String desc, boolean on) {
			this.cat = cat;
			this.id = id;
			this.name = name;
			this.desc = desc;
			this.on = on;
			MODS.add(this);
		}
	}

	static final List<Mod> MODS = new ArrayList<>();

	// Интерфейс
	static final Mod ISLAND = new Mod(0, "island", "Остров", "Панель сверху: FPS, пинг, время", true);
	static final Mod FPS = new Mod(0, "fps", "FPS", "Счётчик кадров", true);
	static final Mod COORDS = new Mod(0, "coords", "Координаты", "Позиция и направление", true);
	static final Mod SPEED = new Mod(0, "speed", "Скорость", "Блоков в секунду", false);
	static final Mod KEYS = new Mod(0, "keys", "KeyStrokes", "WASD, пробел, мышь и CPS", true);
	static final Mod ARMOR = new Mod(0, "armor", "Броня", "Прочность брони", true);
	static final Mod EFFECTS = new Mod(0, "effects", "Эффекты", "Активные эффекты и время", true);
	static final Mod TARGET = new Mod(0, "target", "TargetHUD", "Здоровье и броня цели", true);
	static final Mod INVENTORY = new Mod(0, "inv", "Инвентарь", "Инвентарь на экране", false);
	static final Mod TOTEMS = new Mod(0, "totems", "Тотемы", "Сколько тотемов", true);
	static final Mod COOLDOWN = new Mod(0, "cooldown", "Кулдауны", "Перезарядка предметов", true);
	// Визуалы
	static final Mod JUMP = new Mod(1, "jump", "JumpCircle", "Круг частиц при прыжке", true);
	static final Mod HITFX = new Mod(1, "hitfx", "HitEffect", "Частицы при ударе", true);
	static final Mod DAMAGE = new Mod(1, "damage", "Урон", "Цифры урона у прицела", true);
	static final Mod MARKER = new Mod(1, "marker", "HitMarker", "Крестик при ударе", true);
	static final Mod ESP = new Mod(1, "esp", "TargetESP", "Частицы вокруг цели", true);
	static final Mod KILLFX = new Mod(1, "killfx", "KillEffect", "Салют после победы", true);
	static final Mod TRAIL = new Mod(1, "trail", "Шлейф", "Частицы за игроком", false);
	static final Mod DOT = new Mod(1, "dot", "Точка", "Точка в прицеле", false);
	static final Mod BRIGHT = new Mod(1, "bright", "FullBright", "Светло в темноте", false);
	// Помощники
	static final Mod SPRINT = new Mod(2, "sprint", "AutoSprint", "Бег без Ctrl", true);
	static final Mod ZOOM = new Mod(2, "zoom", "Zoom", "Приближение на клавишу C", true);
	static final Mod POINT = new Mod(2, "point", "Метка", "B ставит метку, стрелка ведёт", true);
	static final Mod TIMER = new Mod(2, "timer", "Таймер", "Время игры и перерывы", true);
	static final Mod NOTIFY = new Mod(2, "notify", "Уведомления", "Сообщения сверху", true);

	static final String[] SIDE = {"Интерфейс", "Визуалы", "Помощники", "Цвет", "Пресет PvP", "Пресет Легит", "Всё выкл"};
	static final int[] COLORS = {0xFF9747FF, 0xFF28DCA0, 0xFF3D8BFF, 0xFFFF4D6D, 0xFFFFA12E};
	static final int WHITE = 0xFFFFFFFF, GRAY = 0xFFAAAAAA, BG = 0x90101018;

	static int color = 0;
	static KeyMapping zoomKey;
	static final long START = System.currentTimeMillis();
	static long nextBreak = START + 3_600_000L;
	static final List<Long> clicks = new ArrayList<>();
	static boolean wasClick, wasGround = true, brightApplied;
	static int oldFov, ticks, targetTime, hitTime, damageTime;
	static double lastX, lastZ, speed;
	static float lastHealth;
	static String damageText = "", note = "";
	static long noteUntil;
	static LivingEntity target;
	static BlockPos point;

	@Override
	public void onInitializeClient() {
		load();
		KeyMapping menuKey = key("KeroVisual Menu", InputConstants.KEY_RSHIFT);
		KeyMapping pointKey = key("KeroVisual Point", InputConstants.KEY_B);
		zoomKey = key("KeroVisual Zoom", InputConstants.KEY_C);

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (menuKey.consumeClick()) mc.gui.setScreen(new Menu());
			while (pointKey.consumeClick()) {
				if (POINT.on && mc.player != null) {
					point = mc.player.blockPosition();
					notice("Метка поставлена");
				}
			}
			tick(mc);
		});

		AttackEntityCallback.EVENT.register((player, level, hand, entity, result) -> {
			if (level.isClientSide() && entity instanceof LivingEntity living) hit(living);
			return InteractionResult.PASS;
		});

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("modid", "hud"), (g, delta) -> draw(g));
	}

	static KeyMapping key(String name, int code) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping(
				name, InputConstants.Type.KEYSYM, code, KeyMapping.Category.MISC));
	}

	static int accent() {
		return COLORS[color];
	}

	static void notice(String text) {
		note = text;
		noteUntil = System.currentTimeMillis() + 2000;
	}

	static void particle(Minecraft mc, SimpleParticleType type, double x, double y, double z,
			double vx, double vy, double vz) {
		if (mc.level != null) mc.level.addParticle(type, x, y, z, vx, vy, vz);
	}

	static void burst(Minecraft mc, SimpleParticleType type, LivingEntity e, int count, double power) {
		for (int i = 0; i < count; i++) {
			particle(mc, type, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(),
					(Math.random() - 0.5) * power, Math.random() * power, (Math.random() - 0.5) * power);
		}
	}

	static void setTarget(LivingEntity e) {
		if (e != target) {
			target = e;
			lastHealth = e.getHealth();
		}
		targetTime = 60;
	}

	static void hit(LivingEntity e) {
		Minecraft mc = Minecraft.getInstance();
		setTarget(e);
		hitTime = 6;
		if (HITFX.on) burst(mc, ParticleTypes.CRIT, e, 12, 0.6);
	}

	static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			target = null;
			point = null;
			return;
		}
		var p = mc.player;
		ticks++;
		double dx = p.getX() - lastX, dz = p.getZ() - lastZ;
		speed = Math.sqrt(dx * dx + dz * dz) * 20;
		lastX = p.getX();
		lastZ = p.getZ();

		if (hitTime > 0) hitTime--;
		if (damageTime > 0) damageTime--;
		if (targetTime > 0) targetTime--;
		if (mc.hitResult instanceof EntityHitResult r && r.getEntity() instanceof LivingEntity living) {
			setTarget(living);
		}
		if (target != null) {
			float health = target.getHealth();
			if (health < lastHealth) {
				damageText = String.format("-%.1f", lastHealth - health);
				damageTime = 30;
				if (health <= 0) {
					if (KILLFX.on) burst(mc, ParticleTypes.TOTEM_OF_UNDYING, target, 60, 1.0);
					notice("Цель повержена");
				}
			}
			lastHealth = health;
			if (ESP.on && health > 0) {
				double a = ticks * 0.35, r = target.getBbWidth() + 0.2;
				double y = target.getY() + target.getBbHeight() * (0.5 + 0.4 * Math.sin(ticks * 0.15));
				for (int i = 0; i < 2; i++) {
					double b = a + i * Math.PI;
					particle(mc, ParticleTypes.END_ROD, target.getX() + Math.cos(b) * r, y,
							target.getZ() + Math.sin(b) * r, 0, 0, 0);
				}
			}
			if (targetTime == 0 || health <= 0) target = null;
		}

		boolean ground = p.onGround();
		if (JUMP.on && wasGround && !ground && p.getDeltaMovement().y > 0) {
			for (int i = 0; i < 32; i++) {
				double a = i * Math.PI * 2 / 32, c = Math.cos(a), s = Math.sin(a);
				particle(mc, ParticleTypes.END_ROD, p.getX() + c * 0.8, p.getY() + 0.1, p.getZ() + s * 0.8,
						c * 0.08, 0, s * 0.08);
			}
		}
		wasGround = ground;
		if (TRAIL.on && speed > 1 && ticks % 2 == 0) {
			particle(mc, ParticleTypes.END_ROD, p.getX(), p.getY() + 0.2, p.getZ(), 0, 0.01, 0);
		}

		if (SPRINT.on && mc.options.keyUp.isDown()) mc.options.keySprint.setDown(true);

		boolean zoom = ZOOM.on && zoomKey.isDown();
		if (zoom && oldFov == 0) {
			oldFov = mc.options.fov().get();
			mc.options.fov().set(30);
		} else if (!zoom && oldFov != 0) {
			mc.options.fov().set(oldFov);
			oldFov = 0;
		}

		if (BRIGHT.on) {
			if (ticks % 100 == 0 || !brightApplied) {
				p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 600, 0, false, false, false));
			}
			brightApplied = true;
		} else if (brightApplied) {
			p.removeEffect(MobEffects.NIGHT_VISION);
			brightApplied = false;
		}

		if (TIMER.on && System.currentTimeMillis() > nextBreak) {
			notice("Час в игре, пора отдохнуть");
			nextBreak += 3_600_000L;
		}
	}

	static void panel(GuiGraphicsExtractor g, String text, int x, int y) {
		Minecraft mc = Minecraft.getInstance();
		g.fill(x, y, x + mc.font.width(text) + 12, y + 14, BG);
		g.fill(x, y, x + 2, y + 14, accent());
		g.text(mc.font, text, x + 7, y + 3, WHITE);
	}

	static void right(GuiGraphicsExtractor g, String text, int y) {
		panel(g, text, g.guiWidth() - Minecraft.getInstance().font.width(text) - 17, y);
	}

	static void center(GuiGraphicsExtractor g, String text, int cx, int y, int textColor) {
		Minecraft mc = Minecraft.getInstance();
		g.text(mc.font, text, cx - mc.font.width(text) / 2, y, textColor);
	}

	static void keyBox(GuiGraphicsExtractor g, String text, KeyMapping k, int x, int y, int w) {
		g.fill(x, y, x + w, y + 18, k.isDown() ? accent() : BG);
		center(g, text, x + w / 2, y + 5, WHITE);
	}

	static String clock(long seconds) {
		return String.format("%d:%02d", seconds / 60, seconds % 60);
	}

	static void draw(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		var p = mc.player;
		if (p == null) return;
		int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
		long now = System.currentTimeMillis();

		if (ISLAND.on) {
			var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(p.getUUID());
			LocalTime t = LocalTime.now();
			String text = "KeroVisual  |  " + mc.getFps() + " FPS  |  " + (info == null ? 0 : info.getLatency())
					+ " ms  |  " + String.format("%02d:%02d", t.getHour(), t.getMinute());
			int half = mc.font.width(text) / 2 + 8;
			g.fill(cx - half, 3, cx + half, 19, BG);
			g.fill(cx - half, 18, cx + half, 19, accent());
			center(g, text, cx, 7, WHITE);
		}
		if (NOTIFY.on && now < noteUntil) {
			int half = mc.font.width(note) / 2 + 8;
			g.fill(cx - half, 23, cx + half, 37, BG);
			center(g, note, cx, 26, accent());
		}

		int y = 5;
		if (FPS.on) { panel(g, "FPS: " + mc.getFps(), 5, y); y += 16; }
		if (COORDS.on) {
			panel(g, "XYZ: " + p.getBlockX() + " " + p.getBlockY() + " " + p.getBlockZ()
					+ "  " + p.getDirection().getName(), 5, y);
			y += 16;
		}
		if (SPEED.on) { panel(g, String.format("Скорость: %.1f", speed), 5, y); y += 16; }
		if (TIMER.on) { panel(g, "В игре: " + clock((now - START) / 1000), 5, y); y += 16; }
		if (POINT.on && point != null) {
			double dx = point.getX() + 0.5 - p.getX(), dz = point.getZ() + 0.5 - p.getZ();
			double angle = Math.toDegrees(Math.atan2(dz, dx)) - 90 - p.getYRot();
			int dir = (int) Math.floorMod(Math.round(angle / 45), 8L);
			String arrow = new String[]{"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"}[dir];
			panel(g, "Метка " + arrow + " " + (int) Math.sqrt(dx * dx + dz * dz) + " м", 5, y);
			y += 16;
		}

		boolean click = mc.options.keyAttack.isDown();
		if (click && !wasClick) clicks.add(now);
		wasClick = click;
		clicks.removeIf(time -> now - time > 1000);
		if (KEYS.on) {
			y += 2;
			keyBox(g, "W", mc.options.keyUp, 25, y, 18);
			keyBox(g, "A", mc.options.keyLeft, 5, y + 20, 18);
			keyBox(g, "S", mc.options.keyDown, 25, y + 20, 18);
			keyBox(g, "D", mc.options.keyRight, 45, y + 20, 18);
			keyBox(g, "SPACE", mc.options.keyJump, 5, y + 40, 58);
			keyBox(g, "ЛКМ", mc.options.keyAttack, 5, y + 60, 28);
			keyBox(g, "ПКМ", mc.options.keyUse, 35, y + 60, 28);
			g.text(mc.font, "CPS " + clicks.size(), 5, y + 81, GRAY);
		}

		int ry = 25;
		if (EFFECTS.on) {
			for (MobEffectInstance e : p.getActiveEffects()) {
				String time = e.isInfiniteDuration() ? "∞" : clock(e.getDuration() / 20);
				right(g, e.getEffect().value().getDisplayName().getString()
						+ " " + (e.getAmplifier() + 1) + "  " + time, ry);
				ry += 16;
			}
		}
		int totems = 0;
		List<ItemStack> cooling = new ArrayList<>();
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (s.is(Items.TOTEM_OF_UNDYING)) totems += s.getCount();
			if (!s.isEmpty() && p.getCooldowns().getCooldownPercent(s, 0) > 0
					&& cooling.stream().noneMatch(o -> o.getItem() == s.getItem())) {
				cooling.add(s);
			}
		}
		if (p.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) totems += p.getOffhandItem().getCount();
		if (TOTEMS.on && totems > 0) { right(g, "Тотемы: " + totems, ry); ry += 16; }
		if (COOLDOWN.on) {
			for (ItemStack s : cooling) {
				right(g, s.getHoverName().getString() + " "
						+ Math.round(p.getCooldowns().getCooldownPercent(s, 0) * 100) + "%", ry);
				ry += 16;
			}
		}

		if (ARMOR.on) {
			int x = cx + 96;
			for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD,
					EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				ItemStack s = p.getItemBySlot(slot);
				if (s.isEmpty()) continue;
				g.item(s, x, h - 20);
				g.itemDecorations(mc.font, s, x, h - 20);
				if (s.isDamageableItem()) {
					int left = 100 * (s.getMaxDamage() - s.getDamageValue()) / s.getMaxDamage();
					center(g, left + "", x + 8, h - 30, left < 20 ? 0xFFFF5555 : WHITE);
				}
				x += 20;
			}
		}
		if (INVENTORY.on) {
			int x = w - 167, iy = cy + 22;
			g.fill(x - 3, iy - 3, x + 163, iy + 55, BG);
			for (int i = 0; i < 27; i++) {
				ItemStack s = p.getInventory().getItem(i + 9);
				int sx = x + (i % 9) * 18, sy = iy + (i / 9) * 18;
				g.item(s, sx, sy);
				g.itemDecorations(mc.font, s, sx, sy);
			}
		}

		if (TARGET.on && target != null) {
			int x = cx + 20, ty = cy + 10;
			g.fill(x, ty, x + 120, ty + 34, BG);
			g.text(mc.font, target.getName().getString(), x + 5, ty + 4, WHITE);
			g.text(mc.font, "HP " + Math.round(target.getHealth()) + "  Броня " + target.getArmorValue(),
					x + 5, ty + 15, GRAY);
			float part = Math.max(0f, Math.min(1f, target.getHealth() / target.getMaxHealth()));
			g.fill(x + 5, ty + 27, x + 115, ty + 30, 0x60FFFFFF);
			g.fill(x + 5, ty + 27, x + 5 + (int) (110 * part), ty + 30, accent());
		}
		if (DAMAGE.on && damageTime > 0) {
			center(g, damageText, cx + 22, cy - 30 + damageTime / 3, 0xFFFF5555);
		}
		if (MARKER.on && hitTime > 0) {
			for (int d = 4; d < 8; d++) {
				g.fill(cx + d, cy + d, cx + d + 1, cy + d + 1, WHITE);
				g.fill(cx - d, cy + d, cx - d + 1, cy + d + 1, WHITE);
				g.fill(cx + d, cy - d, cx + d + 1, cy - d + 1, WHITE);
				g.fill(cx - d, cy - d, cx - d + 1, cy - d + 1, WHITE);
			}
		}
		if (DOT.on) g.fill(cx - 1, cy - 1, cx + 1, cy + 1, accent());
	}

	static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("kerovisual.properties");
	}

	static void load() {
		try (var in = Files.newInputStream(file())) {
			Properties props = new Properties();
			props.load(in);
			for (Mod m : MODS) m.on = Boolean.parseBoolean(props.getProperty(m.id, "" + m.on));
			color = Math.floorMod(Integer.parseInt(props.getProperty("color", "0")), COLORS.length);
		} catch (Exception ignored) {
		}
	}

	static void save() {
		try (var out = Files.newOutputStream(file())) {
			Properties props = new Properties();
			for (Mod m : MODS) props.setProperty(m.id, "" + m.on);
			props.setProperty("color", "" + color);
			props.store(out, "KeroVisual");
		} catch (Exception ignored) {
		}
	}

	static void preset(Mod... enabled) {
		List<Mod> list = List.of(enabled);
		for (Mod m : MODS) m.on = list.contains(m);
	}

	static boolean inside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	static class Menu extends Screen {
		static int cat = 0;

		Menu() {
			super(Component.literal("KeroVisual"));
		}

		@Override
		public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
			super.extractRenderState(g, mx, my, delta);
			int x = (width - 370) / 2, y = (height - 210) / 2;
			g.fill(x, y, x + 370, y + 210, 0xE8101018);
			g.fill(x, y, x + 92, y + 210, 0xFF181822);
			g.text(font, "KeroVisual", x + 10, y + 10, accent());
			for (int i = 0; i < SIDE.length; i++) {
				int sy = y + 28 + i * 22;
				if (i == cat) g.fill(x + 6, sy, x + 86, sy + 18, accent());
				else if (inside(mx, my, x + 6, sy, 80, 18)) g.fill(x + 6, sy, x + 86, sy + 18, 0x40FFFFFF);
				g.text(font, SIDE[i], x + 11, sy + 5, WHITE);
			}
			String hint = "Esc — закрыть";
			int n = 0;
			for (Mod m : MODS) {
				if (m.cat != cat) continue;
				int bx = x + 98 + (n % 2) * 135, by = y + 8 + (n / 2) * 29;
				boolean hover = inside(mx, my, bx, by, 131, 25);
				if (hover) hint = m.desc;
				g.fill(bx, by, bx + 131, by + 25, hover ? 0xFF2C2C3A : 0xFF20202B);
				g.text(font, m.name, bx + 7, by + 9, m.on ? WHITE : GRAY);
				g.fill(bx + 106, by + 8, bx + 124, by + 17, m.on ? accent() : 0xFF555560);
				int knob = m.on ? bx + 116 : bx + 107;
				g.fill(knob, by + 9, knob + 7, by + 16, WHITE);
				n++;
			}
			g.text(font, hint, x + 98, y + 196, GRAY);
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			double mx = event.x(), my = event.y();
			int x = (width - 370) / 2, y = (height - 210) / 2;
			for (int i = 0; i < SIDE.length; i++) {
				if (!inside(mx, my, x + 6, y + 28 + i * 22, 80, 18)) continue;
				if (i < 3) cat = i;
				else if (i == 3) color = (color + 1) % COLORS.length;
				else if (i == 4) preset(ISLAND, KEYS, ARMOR, EFFECTS, TARGET, TOTEMS, COOLDOWN, HITFX,
						DAMAGE, MARKER, ESP, KILLFX, SPRINT, ZOOM, NOTIFY);
				else if (i == 5) preset(FPS, COORDS, ARMOR, EFFECTS, ZOOM, TIMER, NOTIFY);
				else preset();
				save();
				return true;
			}
			int n = 0;
			for (Mod m : MODS) {
				if (m.cat != cat) continue;
				if (inside(mx, my, x + 98 + (n % 2) * 135, y + 8 + (n / 2) * 29, 131, 25)) {
					m.on = !m.on;
					save();
					notice(m.name + (m.on ? " включено" : " выключено"));
					return true;
				}
				n++;
			}
			return super.mouseClicked(event, doubleClick);
		}

		@Override
		public boolean isPauseScreen() {
			return false;
		}
	}
}
