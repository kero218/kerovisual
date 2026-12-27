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
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

public class ExampleModClient implements ClientModInitializer {

	// ================= настройки =================
	static class Opt {
		final String id, name;
		final double min, max, step;
		final String[] modes;
		final boolean bool;
		double value;

		Opt(String id, String name, double value, double min, double max, double step, String[] modes, boolean bool) {
			this.id = id;
			this.name = name;
			this.value = value;
			this.min = min;
			this.max = max;
			this.step = step;
			this.modes = modes;
			this.bool = bool;
		}

		boolean on() {
			return value > 0.5;
		}

		int i() {
			return (int) Math.round(value);
		}

		void set(double v) {
			v = Math.round(v / step) * step;
			value = Math.max(min, Math.min(max, v));
		}

		String text() {
			if (modes != null) return modes[i()];
			return step >= 1 ? "" + i() : String.format(Locale.ROOT, "%.1f", value);
		}
	}

	static Opt flag(String id, String name, boolean def) {
		return new Opt(id, name, def ? 1 : 0, 0, 1, 1, null, true);
	}

	static Opt num(String id, String name, double def, double min, double max, double step) {
		return new Opt(id, name, def, min, max, step, null, false);
	}

	static Opt mode(String id, String name, int def, String... modes) {
		return new Opt(id, name, def, 0, modes.length - 1, 1, modes, false);
	}

	static class Mod {
		final int cat;
		final String id, name, desc;
		final List<Opt> opts = new ArrayList<>();
		boolean on;
		float anim;

		Mod(int cat, String id, String name, String desc, boolean on, Opt... list) {
			this.cat = cat;
			this.id = id;
			this.name = name;
			this.desc = desc;
			this.on = on;
			for (Opt o : list) opts.add(o);
			MODS.add(this);
		}

		Opt o(String key) {
			for (Opt o : opts) if (o.id.equals(key)) return o;
			return opts.get(0);
		}
	}

	interface Drawer {
		int[] draw(GuiGraphicsExtractor g, boolean preview);
	}

	static class Hud {
		final Mod mod;
		final double defX, defY;
		final Drawer drawer;
		final Opt size = num("size", "Размер", 1, 0.5, 2.5, 0.1);
		double x, y;
		float px, py;
		int w = 60, h = 16;
		boolean visible;

		Hud(Mod mod, double x, double y, Drawer drawer) {
			this.mod = mod;
			this.defX = this.x = x;
			this.defY = this.y = y;
			this.drawer = drawer;
			mod.opts.add(size);
			HUDS.add(this);
		}
	}

	static final List<Mod> MODS = new ArrayList<>();
	static final List<Hud> HUDS = new ArrayList<>();
	static final String[] CATS = {"Бой", "Визуалы", "Интерфейс", "Косметика", "Утилиты", "Настройки"};
	static final String[] CAT_DESC = {"Функции для ПвП", "Красота в мире", "Элементы на экране",
			"Украшения вокруг вас", "Помощники", "Тема, HUD и конфиги"};
	static final String[] PARTICLES = {"Звёзды", "Крит", "Магия", "Пламя", "Синее пламя", "Сердца", "Искры", "Снег", "Тотем", "Изумруды"};
	static final int[] COLORS = {0xFFA77BFF, 0xFF28DCA0, 0xFF4C9BFF, 0xFFFF5C7A, 0xFFFFA63D, 0xFFFF77D4};

	static final Opt ACCENT = mode("accent", "Цвет темы", 0, "Фиолетовый", "Мятный", "Синий", "Красный", "Оранжевый", "Розовый");
	static final Opt ALPHA = num("alpha", "Непрозрачность панелей", 65, 20, 95, 5);
	static final Opt ROUND = num("round", "Скругление углов", 5, 0, 8, 1);
	static final Opt[] THEME = {ACCENT, ALPHA, ROUND};

	// Бой
	static final Mod HITFX = new Mod(0, "hitfx", "Hit Effect", "Частицы при ударе по цели", true,
			mode("type", "Частицы", 1, PARTICLES), num("count", "Количество", 14, 4, 40, 1), num("power", "Разлёт", 0.6, 0.2, 1.5, 0.1));
	static final Mod HITSOUND = new Mod(0, "hitsound", "Hit Sound", "Звук при попадании", true,
			mode("type", "Звук", 0, "Дзынь", "Стрела", "Щелчок", "Наковальня"), num("vol", "Громкость", 0.6, 0.1, 1, 0.1), num("pitch", "Тон", 1.2, 0.5, 2, 0.1));
	static final Mod MARKER = new Mod(0, "marker", "Hit Marker", "Крестик в прицеле при ударе", true,
			num("len", "Длина", 5, 3, 10, 1), flag("red", "Красный", false));
	static final Mod DAMAGE = new Mod(0, "damage", "Damage Numbers", "Сколько урона вы нанесли", true,
			num("big", "Размер цифр", 1.2, 0.8, 3, 0.2));
	static final Mod ESP = new Mod(0, "esp", "Target ESP", "Подсвечивает цель частицами", true,
			mode("style", "Стиль", 0, "Спираль", "Кольцо", "Двойное"), mode("type", "Частицы", 0, PARTICLES), num("speed", "Скорость", 0.4, 0.1, 1, 0.1));
	static final Mod KILL = new Mod(0, "kill", "Kill Effect", "Эффект, когда цель повержена", true,
			mode("type", "Частицы", 8, PARTICLES), num("count", "Количество", 60, 20, 150, 5), flag("sound", "Звук победы", true));
	// Визуалы
	static final Mod JUMP = new Mod(1, "jump", "Jump Circle", "Кольцо при прыжке", true,
			mode("type", "Частицы", 0, PARTICLES), num("radius", "Радиус", 0.8, 0.3, 2.5, 0.1), num("count", "Количество", 32, 12, 72, 4));
	static final Mod BRIGHT = new Mod(1, "bright", "Full Bright", "Светло даже в темноте", false);
	static final Mod CROSS = new Mod(1, "cross", "Custom Crosshair", "Свой прицел поверх обычного", false,
			mode("style", "Стиль", 0, "Точка", "Крест", "Круг"), num("len", "Размер", 3, 1, 8, 1));
	// Интерфейс
	static final Mod WATER = new Mod(2, "water", "Watermark", "Название, FPS, пинг и время", true,
			flag("fps", "FPS", true), flag("ping", "Пинг", true), flag("time", "Часы", true));
	static final Mod COORDS = new Mod(2, "coords", "Coordinates", "Координаты и скорость", true,
			flag("dir", "Направление", true), flag("bps", "Скорость (BPS)", true));
	static final Mod INFO = new Mod(2, "info", "Info", "Время игры, память, метка", true,
			flag("session", "Время игры", true), flag("memory", "Память", false));
	static final Mod KEYS = new Mod(2, "keys", "KeyStrokes", "Нажатия клавиш и CPS", true,
			flag("mouse", "Мышь", true), flag("space", "Пробел", true), flag("cps", "CPS", true));
	static final Mod ARMOR = new Mod(2, "armor", "Armor HUD", "Прочность брони", true,
			flag("percent", "Проценты", true), flag("vertical", "Вертикально", false));
	static final Mod EFFECTS = new Mod(2, "effects", "Potion HUD", "Активные эффекты", true);
	static final Mod TARGET = new Mod(2, "target", "Target HUD", "Здоровье и экипировка цели", true,
			num("keep", "Держать, сек", 3, 1, 8, 1), flag("items", "Экипировка", true));
	static final Mod INVENTORY = new Mod(2, "inv", "Inventory", "Инвентарь на экране", true);
	static final Mod COUNTERS = new Mod(2, "count", "Item Counters", "Тотемы, яблоки, жемчуг, зелья", true,
			flag("zero", "Показывать нули", true));
	static final Mod COOLDOWN = new Mod(2, "cool", "Cooldowns", "Перезарядка предметов", true);
	// Косметика
	static final Mod TRAIL = new Mod(3, "trail", "Trail", "Шлейф за игроком", false,
			mode("type", "Частицы", 0, PARTICLES), num("rate", "Густота", 2, 1, 5, 1));
	static final Mod AURA = new Mod(3, "aura", "Aura", "Нимб или вихрь (видно по F5)", false,
			mode("style", "Стиль", 0, "Нимб", "Вихрь"), mode("type", "Частицы", 0, PARTICLES));
	static final Mod AMBIENT = new Mod(3, "ambient", "World Particles", "Частицы летают вокруг", true,
			mode("type", "Частицы", 0, PARTICLES), num("amount", "Количество", 2, 1, 10, 1), num("radius", "Радиус", 12, 4, 24, 1));
	// Утилиты
	static final Mod SPRINT = new Mod(4, "sprint", "Auto Sprint", "Бег без клавиши Ctrl", true);
	static final Mod ZOOM = new Mod(4, "zoom", "Zoom", "Приближение на клавишу C", true,
			num("fov", "Сила (меньше = ближе)", 30, 30, 60, 5), flag("smooth", "Плавно", true));
	static final Mod POINT = new Mod(4, "point", "Waypoint", "B ставит метку, стрелка ведёт", true);
	static final Mod REST = new Mod(4, "rest", "Break Reminder", "Напоминает отдохнуть", true,
			num("min", "Каждые, минут", 60, 15, 120, 5));
	static final Mod NOTIFY = new Mod(4, "notify", "Notifications", "Сообщения сверху экрана", true,
			num("sec", "Сколько секунд", 2, 1, 5, 1));

	// ================= состояние =================
	static KeyMapping zoomKey;
	static final long START = System.currentTimeMillis();
	static long lastRest = START, noteUntil;
	static final List<Long> left = new ArrayList<>(), rightClicks = new ArrayList<>();
	static boolean wasLeft, wasRight, wasGround = true, brightApplied;
	static int ticks, baseFov, targetTicks, hitTicks, damageTicks, attackedTicks;
	static double curFov, lastX, lastZ, speed;
	static float lastHealth, shownHealth;
	static String damageText = "", note = "";
	static LivingEntity target, attacked;
	static BlockPos point;

	@Override
	public void onInitializeClient() {
		createHud();
		loadConfig(file("kerovisual"));
		KeyMapping menuKey = bind("KeroVisual Menu", InputConstants.KEY_RSHIFT);
		KeyMapping pointKey = bind("KeroVisual Point", InputConstants.KEY_B);
		zoomKey = bind("KeroVisual Zoom", InputConstants.KEY_C);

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

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("modid", "hud"), (g, delta) -> overlay(g));
	}

	static KeyMapping bind(String name, int code) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping(
				name, InputConstants.Type.KEYSYM, code, KeyMapping.Category.MISC));
	}

	// ================= эффекты =================
	static SimpleParticleType type(int i) {
		return switch (i) {
			case 1 -> ParticleTypes.CRIT;
			case 2 -> ParticleTypes.ENCHANTED_HIT;
			case 3 -> ParticleTypes.FLAME;
			case 4 -> ParticleTypes.SOUL_FIRE_FLAME;
			case 5 -> ParticleTypes.HEART;
			case 6 -> ParticleTypes.ELECTRIC_SPARK;
			case 7 -> ParticleTypes.SNOWFLAKE;
			case 8 -> ParticleTypes.TOTEM_OF_UNDYING;
			case 9 -> ParticleTypes.HAPPY_VILLAGER;
			default -> ParticleTypes.END_ROD;
		};
	}

	static void spawn(Opt particle, double x, double y, double z, double vx, double vy, double vz) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) mc.level.addParticle(type(particle.i()), x, y, z, vx, vy, vz);
	}

	static void burst(Opt particle, LivingEntity e, int count, double power) {
		for (int i = 0; i < count; i++) {
			spawn(particle, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(),
					(Math.random() - 0.5) * power, Math.random() * power * 0.7, (Math.random() - 0.5) * power);
		}
	}

	static void notice(String text) {
		note = text;
		noteUntil = System.currentTimeMillis() + NOTIFY.o("sec").i() * 1000L;
	}

	static void setTarget(LivingEntity e) {
		if (e != target) {
			target = e;
			lastHealth = shownHealth = e.getHealth();
		}
		targetTicks = TARGET.o("keep").i() * 20;
	}

	static void hit(LivingEntity e) {
		Minecraft mc = Minecraft.getInstance();
		setTarget(e);
		attacked = e;
		attackedTicks = 100;
		hitTicks = 7;
		if (HITFX.on) burst(HITFX.o("type"), e, HITFX.o("count").i(), HITFX.o("power").value);
		if (HITSOUND.on && mc.player != null) {
			SoundEvent sound = switch (HITSOUND.o("type").i()) {
				case 1 -> SoundEvents.ARROW_HIT_PLAYER;
				case 2 -> SoundEvents.ITEM_PICKUP;
				case 3 -> SoundEvents.ANVIL_LAND;
				default -> SoundEvents.EXPERIENCE_ORB_PICKUP;
			};
			mc.player.playSound(sound, (float) HITSOUND.o("vol").value, (float) HITSOUND.o("pitch").value);
		}
	}

	static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			target = attacked = null;
			point = null;
			return;
		}
		var p = mc.player;
		ticks++;
		double dx = p.getX() - lastX, dz = p.getZ() - lastZ;
		speed = Math.sqrt(dx * dx + dz * dz) * 20;
		lastX = p.getX();
		lastZ = p.getZ();

		if (hitTicks > 0) hitTicks--;
		if (damageTicks > 0) damageTicks--;
		if (targetTicks > 0) targetTicks--;
		if (attackedTicks > 0) attackedTicks--;
		else attacked = null;
		if (mc.hitResult instanceof EntityHitResult r && r.getEntity() instanceof LivingEntity living) setTarget(living);
		if (target != null) combat(mc);

		boolean ground = p.onGround();
		if (JUMP.on && wasGround && !ground && p.getDeltaMovement().y > 0) {
			int count = JUMP.o("count").i();
			double radius = JUMP.o("radius").value;
			for (int i = 0; i < count; i++) {
				double a = i * Math.PI * 2 / count, c = Math.cos(a), s = Math.sin(a);
				spawn(JUMP.o("type"), p.getX() + c * radius, p.getY() + 0.1, p.getZ() + s * radius, c * 0.06, 0, s * 0.06);
			}
		}
		wasGround = ground;

		if (TRAIL.on && speed > 1) {
			for (int i = 0; i < TRAIL.o("rate").i(); i++) {
				spawn(TRAIL.o("type"), p.getX() + (Math.random() - 0.5) * 0.4, p.getY() + 0.2,
						p.getZ() + (Math.random() - 0.5) * 0.4, 0, 0.01, 0);
			}
		}
		if (AURA.on) {
			double a = ticks * 0.45;
			boolean halo = AURA.o("style").i() == 0;
			for (int i = 0; i < 2; i++) {
				double b = a + i * Math.PI, r = halo ? 0.45 : 0.8;
				double y = halo ? p.getY() + p.getBbHeight() + 0.35 : p.getY() + (ticks % 40) / 40.0 * p.getBbHeight();
				spawn(AURA.o("type"), p.getX() + Math.cos(b) * r, y, p.getZ() + Math.sin(b) * r, 0, 0, 0);
			}
		}
		if (AMBIENT.on && ticks % 2 == 0) {
			double r = AMBIENT.o("radius").value;
			for (int i = 0; i < AMBIENT.o("amount").i(); i++) {
				spawn(AMBIENT.o("type"), p.getX() + (Math.random() - 0.5) * 2 * r, p.getY() + Math.random() * 7,
						p.getZ() + (Math.random() - 0.5) * 2 * r, 0, -0.01, 0);
			}
		}

		if (SPRINT.on && mc.options.keyUp.isDown()) mc.options.keySprint.setDown(true);
		zoom(mc);

		if (BRIGHT.on) {
			if (!brightApplied || ticks % 100 == 0) {
				p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 600, 0, false, false, false));
			}
			brightApplied = true;
		} else if (brightApplied) {
			p.removeEffect(MobEffects.NIGHT_VISION);
			brightApplied = false;
		}

		if (REST.on && System.currentTimeMillis() - lastRest > REST.o("min").i() * 60_000L) {
			notice("Пора сделать перерыв");
			lastRest = System.currentTimeMillis();
		}
	}

	static void combat(Minecraft mc) {
		float health = target.getHealth();
		if (target == attacked && health < lastHealth) {
			damageText = String.format(Locale.ROOT, "-%.1f", lastHealth - health);
			damageTicks = 30;
			if (health <= 0) {
				if (KILL.on) {
					burst(KILL.o("type"), target, KILL.o("count").i(), 1.0);
					if (KILL.o("sound").on()) mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1f, 0.6f);
				}
				notice("Цель повержена");
				attacked = null;
			}
		}
		lastHealth = health;
		if (ESP.on && health > 0) {
			int style = ESP.o("style").i();
			double a = ticks * ESP.o("speed").value, r = target.getBbWidth() + 0.2;
			double wave = style == 1 ? 0.5 : 0.5 + 0.45 * Math.sin(ticks * 0.15);
			for (int i = 0; i < (style == 2 ? 4 : 2); i++) {
				double b = a + i * Math.PI + (i > 1 ? Math.PI / 2 : 0);
				double y = target.getY() + target.getBbHeight() * (i > 1 ? 1 - wave : wave);
				spawn(ESP.o("type"), target.getX() + Math.cos(b) * r, y, target.getZ() + Math.sin(b) * r, 0, 0, 0);
			}
		}
		if (targetTicks == 0 || health <= 0) target = null;
	}

	static void zoom(Minecraft mc) {
		boolean down = ZOOM.on && zoomKey.isDown();
		if (down && baseFov == 0) {
			baseFov = mc.options.fov().get();
			curFov = baseFov;
		}
		if (baseFov == 0) return;
		double goal = down ? ZOOM.o("fov").value : baseFov;
		curFov = ZOOM.o("smooth").on() ? curFov + (goal - curFov) * 0.5 : goal;
		if (!down && Math.abs(curFov - baseFov) < 1.5) {
			mc.options.fov().set(baseFov);
			baseFov = 0;
		} else {
			mc.options.fov().set((int) Math.round(curFov));
		}
	}

	// ================= рисование =================
	static int accent() {
		return COLORS[ACCENT.i()];
	}

	static int glass() {
		return ((int) (ALPHA.value * 2.55) << 24) | 0x171B26;
	}

	static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
		r = Math.min(r, Math.min(w, h) / 2);
		g.fill(x, y + r, x + w, y + h - r, color);
		for (int i = 0; i < r; i++) {
			double d = r - i - 0.5;
			int cut = (int) Math.round(r - Math.sqrt(r * r - d * d));
			g.fill(x + cut, y + i, x + w - cut, y + i + 1, color);
			g.fill(x + cut, y + h - i - 1, x + w - cut, y + h - i, color);
		}
	}

	static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		box(g, x, y, w, h, ROUND.i(), glass());
	}

	static int width(String s) {
		return Minecraft.getInstance().font.width(s);
	}

	static void write(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		g.text(Minecraft.getInstance().font, s, x, y, color);
	}

	static void scaled(GuiGraphicsExtractor g, String s, float x, float y, float scale, int color) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		write(g, s, 0, 0, color);
		g.pose().popMatrix();
	}

	static void icon(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
		g.item(stack, x, y);
		g.itemDecorations(Minecraft.getInstance().font, stack, x, y);
	}

	static int bar(GuiGraphicsExtractor g, int x, List<String[]> parts) {
		int total = 8;
		for (String[] s : parts) total += width(s[0]) + width(s[1]) + 11;
		total -= 3;
		panel(g, x, 0, total, 16);
		int cx = x + 7;
		for (int i = 0; i < parts.size(); i++) {
			String[] s = parts.get(i);
			if (i > 0) g.fill(cx - 6, 4, cx - 5, 12, 0x50FFFFFF);
			write(g, s[0], cx, 4, 0xFF9AA0AE);
			write(g, s[1], cx + width(s[0]), 4, 0xFFFFFFFF);
			cx += width(s[0]) + width(s[1]) + 11;
		}
		return total;
	}

	static String clock(long seconds) {
		if (seconds >= 3600) return String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
		return String.format("%d:%02d", seconds / 60, seconds % 60);
	}

	static int countItem(Item item) {
		var p = Minecraft.getInstance().player;
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (s.is(item)) n += s.getCount();
		}
		if (p.getOffhandItem().is(item)) n += p.getOffhandItem().getCount();
		return n;
	}

	static void createHud() {
		new Hud(WATER, 0, 0, (g, preview) -> {
			Minecraft mc = Minecraft.getInstance();
			box(g, 0, 0, 16, 16, ROUND.i(), glass());
			write(g, "K", 5, 4, accent());
			List<String[]> parts = new ArrayList<>();
			parts.add(new String[]{"", "KeroVisual"});
			if (WATER.o("fps").on()) parts.add(new String[]{"FPS: ", "" + mc.getFps()});
			if (WATER.o("ping").on()) {
				var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
				parts.add(new String[]{"Ping: ", (info == null ? 0 : info.getLatency()) + "ms"});
			}
			if (WATER.o("time").on()) {
				LocalTime t = LocalTime.now();
				parts.add(new String[]{"Time: ", String.format("%02d:%02d:%02d", t.getHour(), t.getMinute(), t.getSecond())});
			}
			return new int[]{20 + bar(g, 20, parts), 16};
		});

		new Hud(COORDS, 0, 0.08, (g, preview) -> {
			var p = Minecraft.getInstance().player;
			List<String[]> parts = new ArrayList<>();
			parts.add(new String[]{"", p.getBlockX() + ", " + p.getBlockY() + ", " + p.getBlockZ()});
			if (COORDS.o("dir").on()) parts.add(new String[]{"", p.getDirection().getName()});
			if (COORDS.o("bps").on()) parts.add(new String[]{"BPS: ", String.format(Locale.ROOT, "%.1f", speed)});
			return new int[]{bar(g, 0, parts), 16};
		});

		new Hud(INFO, 0, 0.16, (g, preview) -> {
			var p = Minecraft.getInstance().player;
			List<String[]> rows = new ArrayList<>();
			if (INFO.o("session").on()) rows.add(new String[]{"В игре: ", clock((System.currentTimeMillis() - START) / 1000)});
			if (INFO.o("memory").on()) {
				Runtime rt = Runtime.getRuntime();
				rows.add(new String[]{"Память: ", (rt.totalMemory() - rt.freeMemory()) / 1048576 + " МБ"});
			}
			if (POINT.on && point != null) {
				double dx = point.getX() + 0.5 - p.getX(), dz = point.getZ() + 0.5 - p.getZ();
				double angle = Math.toDegrees(Math.atan2(dz, dx)) - 90 - p.getYRot();
				int dir = (int) Math.floorMod(Math.round(angle / 45), 8L);
				String arrow = new String[]{"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"}[dir];
				rows.add(new String[]{"Метка " + arrow + " ", (int) Math.sqrt(dx * dx + dz * dz) + " м"});
			}
			if (rows.isEmpty()) return null;
			int max = 0, y = 0;
			for (String[] row : rows) {
				g.pose().pushMatrix();
				g.pose().translate(0, y);
				max = Math.max(max, bar(g, 0, List.<String[]>of(row)));
				g.pose().popMatrix();
				y += 18;
			}
			return new int[]{max, y - 2};
		});

		new Hud(KEYS, 0, 0.66, (g, preview) -> {
			var o = Minecraft.getInstance().options;
			key(g, "W", o.keyUp.isDown(), 22, 0, 20, 20, "");
			key(g, "A", o.keyLeft.isDown(), 0, 22, 20, 20, "");
			key(g, "S", o.keyDown.isDown(), 22, 22, 20, 20, "");
			key(g, "D", o.keyRight.isDown(), 44, 22, 20, 20, "");
			int y = 44;
			if (KEYS.o("mouse").on()) {
				boolean cps = KEYS.o("cps").on();
				key(g, "LMB", o.keyAttack.isDown(), 0, y, 31, 22, cps ? left.size() + " CPS" : "");
				key(g, "RMB", o.keyUse.isDown(), 33, y, 31, 22, cps ? rightClicks.size() + " CPS" : "");
				y += 24;
			}
			if (KEYS.o("space").on()) {
				key(g, "Space", o.keyJump.isDown(), 0, y, 64, 14, "");
				y += 16;
			}
			return new int[]{64, y - 2};
		});

		new Hud(ARMOR, 0.72, 1, (g, preview) -> {
			var p = Minecraft.getInstance().player;
			List<ItemStack> list = new ArrayList<>();
			for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				ItemStack s = p.getItemBySlot(slot);
				if (!s.isEmpty()) list.add(s);
			}
			if (list.isEmpty()) {
				if (!preview) return null;
				list = List.of(new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE),
						new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS));
			}
			boolean vertical = ARMOR.o("vertical").on(), percent = ARMOR.o("percent").on();
			int cw = vertical ? (percent ? 46 : 22) : 22, ch = vertical ? 20 : (percent ? 30 : 22);
			int w = vertical ? cw : cw * list.size(), h = vertical ? ch * list.size() : ch;
			panel(g, 0, 0, w, h);
			for (int i = 0; i < list.size(); i++) {
				ItemStack s = list.get(i);
				int x = vertical ? 0 : i * cw, y = vertical ? i * ch : 0;
				icon(g, s, x + 3, y + 2);
				if (percent && s.isDamageableItem()) {
					int v = 100 * (s.getMaxDamage() - s.getDamageValue()) / s.getMaxDamage();
					int color = v < 20 ? 0xFFFF5555 : 0xFFFFFFFF;
					if (vertical) write(g, v + "%", x + 22, y + 6, color);
					else scaled(g, v + "%", x + 4, y + 20, 0.75f, color);
				}
			}
			return new int[]{w, h};
		});

		new Hud(EFFECTS, 1, 0, (g, preview) -> {
			var p = Minecraft.getInstance().player;
			List<String[]> rows = new ArrayList<>();
			for (MobEffectInstance e : p.getActiveEffects()) {
				String time = e.isInfiniteDuration() ? "∞" : clock(e.getDuration() / 20);
				rows.add(new String[]{e.getEffect().value().getDisplayName().getString() + " " + (e.getAmplifier() + 1), time});
			}
			if (rows.isEmpty()) {
				if (!preview) return null;
				rows.add(new String[]{"Скорость 2", "1:30"});
			}
			int w = 80;
			for (String[] r : rows) w = Math.max(w, width(r[0]) + width(r[1]) + 24);
			int y = 0;
			for (String[] r : rows) {
				panel(g, 0, y, w, 16);
				g.fill(3, y + 4, 5, y + 12, accent());
				write(g, r[0], 9, y + 4, 0xFFFFFFFF);
				write(g, r[1], w - width(r[1]) - 6, y + 4, 0xFF9AA0AE);
				y += 18;
			}
			return new int[]{w, y - 2};
		});

		new Hud(TARGET, 0.56, 0.56, (g, preview) -> {
			var p = Minecraft.getInstance().player;
			LivingEntity t = target != null ? target : (preview ? p : null);
			if (t == null) return null;
			boolean items = TARGET.o("items").on();
			int h = items ? 54 : 36;
			panel(g, 0, 0, 134, h);
			shownHealth += (t.getHealth() - shownHealth) * 0.15f;
			write(g, t.getName().getString(), 7, 6, 0xFFFFFFFF);
			write(g, String.format(Locale.ROOT, "HP %.1f  Броня %d", t.getHealth(), t.getArmorValue()), 7, 17, 0xFF9AA0AE);
			float part = Math.max(0f, Math.min(1f, shownHealth / t.getMaxHealth()));
			box(g, 7, 28, 120, 4, 2, 0x50FFFFFF);
			if (part > 0.03f) box(g, 7, 28, (int) (120 * part), 4, 2, accent());
			if (items) {
				int x = 7;
				for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD,
						EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
					ItemStack s = t.getItemBySlot(slot);
					if (s.isEmpty()) continue;
					icon(g, s, x, 35);
					x += 19;
				}
			}
			return new int[]{134, h};
		});

		new Hud(INVENTORY, 1, 0.27, (g, preview) -> {
			var p = Minecraft.getInstance().player;
			panel(g, 0, 0, 170, 74);
			write(g, "➤ Inventory", 6, 5, 0xFFC8CCD6);
			for (int i = 0; i < 27; i++) {
				int x = 4 + (i % 9) * 18, y = 17 + (i / 9) * 18;
				box(g, x, y, 17, 17, 3, 0x28FFFFFF);
				icon(g, p.getInventory().getItem(i + 9), x, y);
			}
			return new int[]{170, 74};
		});

		new Hud(COUNTERS, 0, 0.28, (g, preview) -> {
			Item[] items = {Items.TOTEM_OF_UNDYING, Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.ENDER_PEARL, Items.SPLASH_POTION};
			int y = 0;
			for (Item item : items) {
				int n = countItem(item);
				if (n == 0 && !preview && !COUNTERS.o("zero").on()) continue;
				panel(g, 0, y, 40, 18);
				g.item(new ItemStack(item), 3, y + 1);
				write(g, "" + n, 24, y + 5, 0xFFFFFFFF);
				y += 20;
			}
			return y == 0 ? null : new int[]{40, y - 2};
		});

		new Hud(COOLDOWN, 0.1, 0.28, (g, preview) -> {
			var p = Minecraft.getInstance().player;
			List<ItemStack> list = new ArrayList<>();
			for (int i = 0; i < 36; i++) {
				ItemStack s = p.getInventory().getItem(i);
				if (!s.isEmpty() && p.getCooldowns().getCooldownPercent(s, 0) > 0
						&& list.stream().noneMatch(o -> o.getItem() == s.getItem())) list.add(s);
			}
			if (list.isEmpty()) {
				if (!preview) return null;
				list.add(new ItemStack(Items.ENDER_PEARL));
			}
			int y = 0;
			for (ItemStack s : list) {
				panel(g, 0, y, 56, 18);
				g.item(s, 3, y + 1);
				write(g, Math.round(p.getCooldowns().getCooldownPercent(s, 0) * 100) + "%", 24, y + 5, 0xFFFFFFFF);
				y += 20;
			}
			return new int[]{56, y - 2};
		});
	}

	static void key(GuiGraphicsExtractor g, String name, boolean down, int x, int y, int w, int h, String sub) {
		box(g, x, y, w, h, ROUND.i(), down ? accent() : glass());
		int ty = sub.isEmpty() ? y + (h - 8) / 2 : y + 3;
		write(g, name, x + (w - width(name)) / 2, ty, 0xFFFFFFFF);
		if (!sub.isEmpty()) scaled(g, sub, x + (w - width(sub) * 0.7f) / 2, y + 13, 0.7f, 0xFFB0B4C0);
	}

	static void drawHud(GuiGraphicsExtractor g, Hud hud, boolean preview) {
		float s = (float) hud.size.value;
		float px = (float) Math.max(2, Math.min(hud.x * g.guiWidth(), g.guiWidth() - hud.w * s - 2));
		float py = (float) Math.max(2, Math.min(hud.y * g.guiHeight(), g.guiHeight() - hud.h * s - 2));
		g.pose().pushMatrix();
		g.pose().translate(px, py);
		g.pose().scale(s, s);
		int[] size = hud.drawer.draw(g, preview);
		g.pose().popMatrix();
		hud.visible = size != null;
		if (size != null) {
			hud.w = size[0];
			hud.h = size[1];
		}
		hud.px = px;
		hud.py = py;
	}

	static void overlay(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.screen() instanceof Editor) return;
		long now = System.currentTimeMillis();
		boolean l = mc.options.keyAttack.isDown(), r = mc.options.keyUse.isDown();
		if (l && !wasLeft) left.add(now);
		if (r && !wasRight) rightClicks.add(now);
		wasLeft = l;
		wasRight = r;
		left.removeIf(t -> now - t > 1000);
		rightClicks.removeIf(t -> now - t > 1000);

		for (Hud hud : HUDS) if (hud.mod.on) drawHud(g, hud, false);

		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
		if (NOTIFY.on && now < noteUntil) {
			int w = width(note) + 26;
			panel(g, cx - w / 2, 24, w, 18);
			box(g, cx - w / 2 + 7, 30, 6, 6, 3, accent());
			write(g, note, cx - w / 2 + 18, 29, 0xFFFFFFFF);
		}
		if (CROSS.on) {
			int len = CROSS.o("len").i(), style = CROSS.o("style").i();
			if (style == 0) box(g, cx - len / 2 - 1, cy - len / 2 - 1, len + 1, len + 1, len, accent());
			if (style == 1) {
				g.fill(cx - len - 2, cy, cx - 2, cy + 1, accent());
				g.fill(cx + 2, cy, cx + len + 2, cy + 1, accent());
				g.fill(cx, cy - len - 2, cx + 1, cy - 2, accent());
				g.fill(cx, cy + 2, cx + 1, cy + len + 2, accent());
			}
			if (style == 2) {
				for (int i = 0; i < 32; i++) {
					int x = cx + (int) Math.round(Math.cos(i * Math.PI / 16) * (len + 2));
					int y = cy + (int) Math.round(Math.sin(i * Math.PI / 16) * (len + 2));
					g.fill(x, y, x + 1, y + 1, accent());
				}
			}
		}
		if (MARKER.on && hitTicks > 0) {
			int color = MARKER.o("red").on() ? 0xFFFF4444 : 0xFFFFFFFF;
			for (int d = 4; d < 4 + MARKER.o("len").i(); d++) {
				for (int sx = -1; sx <= 1; sx += 2) {
					for (int sy = -1; sy <= 1; sy += 2) g.fill(cx + sx * d, cy + sy * d, cx + sx * d + 1, cy + sy * d + 1, color);
				}
			}
		}
		if (DAMAGE.on && damageTicks > 0) {
			float big = (float) DAMAGE.o("big").value;
			scaled(g, damageText, cx + 14, cy - 34 + damageTicks / 3f, big, 0xFFFF6666);
		}
	}

	// ================= конфиг =================
	static Path file(String name) {
		return FabricLoader.getInstance().getConfigDir().resolve(name + ".properties");
	}

	static double number(Properties props, String key, double def) {
		try {
			return Double.parseDouble(props.getProperty(key, "" + def));
		} catch (NumberFormatException e) {
			return def;
		}
	}

	static boolean loadConfig(Path path) {
		try (var in = Files.newInputStream(path)) {
			Properties props = new Properties();
			props.load(in);
			for (Mod m : MODS) {
				m.on = Boolean.parseBoolean(props.getProperty("mod." + m.id, "" + m.on));
				for (Opt o : m.opts) o.set(number(props, "opt." + m.id + "." + o.id, o.value));
			}
			for (Opt o : THEME) o.set(number(props, "theme." + o.id, o.value));
			for (Hud h : HUDS) {
				h.x = number(props, "hud." + h.mod.id + ".x", h.x);
				h.y = number(props, "hud." + h.mod.id + ".y", h.y);
			}
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	static void saveConfig(Path path) {
		try (var out = Files.newOutputStream(path)) {
			Properties props = new Properties();
			for (Mod m : MODS) {
				props.setProperty("mod." + m.id, "" + m.on);
				for (Opt o : m.opts) props.setProperty("opt." + m.id + "." + o.id, "" + o.value);
			}
			for (Opt o : THEME) props.setProperty("theme." + o.id, "" + o.value);
			for (Hud h : HUDS) {
				props.setProperty("hud." + h.mod.id + ".x", "" + h.x);
				props.setProperty("hud." + h.mod.id + ".y", "" + h.y);
			}
			props.store(out, "KeroVisual");
		} catch (Exception e) {
			notice("Не удалось сохранить конфиг");
		}
	}

	static boolean inside(double mx, double my, double x, double y, double w, double h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	static void toggle(GuiGraphicsExtractor g, int x, int y, float anim) {
		box(g, x, y, 22, 11, 5, anim > 0.5f ? accent() : 0xFF4A4F5C);
		box(g, x + 1 + (int) (11 * anim), y + 1, 9, 9, 4, 0xFFFFFFFF);
	}

	// ================= меню =================
	static class Menu extends Screen {
		static int cat = 0;
		Mod opened;
		Opt dragOpt;
		int dragX, scroll, max;
		String query = "";

		Menu() {
			super(Component.literal("KeroVisual"));
		}

		int w() {
			return Math.min(430, width - 10);
		}

		int h() {
			return Math.min(252, height - 10);
		}

		int x() {
			return (width - w()) / 2;
		}

		int y() {
			return (height - h()) / 2;
		}

		@Override
		protected void init() {
			EditBox search = new EditBox(font, x() + 18, y() + 58, 80, 10, Component.literal("Поиск"));
			search.setBordered(false);
			search.setHint(Component.literal("Поиск..."));
			search.setResponder(s -> {
				query = s.toLowerCase(Locale.ROOT);
				opened = null;
				scroll = 0;
			});
			addRenderableWidget(search);
		}

		List<Mod> shown() {
			List<Mod> list = new ArrayList<>();
			for (Mod m : MODS) {
				boolean match = query.isEmpty() ? m.cat == cat
						: (m.name + " " + m.desc).toLowerCase(Locale.ROOT).contains(query);
				if (match) list.add(m);
			}
			return list;
		}

		boolean settingsPage() {
			return opened == null && query.isEmpty() && cat == 5;
		}

		@Override
		public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
			int x = x(), y = y(), w = w(), h = h();
			if (dragOpt != null) dragOpt.set(dragOpt.min + (mx - dragX) / 90.0 * (dragOpt.max - dragOpt.min));
			box(g, x, y, w, h, 10, 0xD81C2130);
			box(g, x + 6, y + 6, 100, h - 12, 8, 0x90121622);
			scaled(g, "K", x + 45, y + 10, 3f, accent());
			write(g, "KeroVisual", x + 56 - width("KeroVisual") / 2, y + 35, 0xFFFFFFFF);
			write(g, "2.0", x + 56 - width("2.0") / 2, y + 45, accent());
			box(g, x + 12, y + 55, 88, 14, 4, 0x30FFFFFF);
			for (int i = 0; i < CATS.length; i++) {
				int cy = y + 75 + i * 19;
				boolean sel = i == cat && query.isEmpty();
				if (sel) box(g, x + 12, cy, 88, 17, 5, accent() & 0xB0FFFFFF);
				else if (inside(mx, my, x + 12, cy, 88, 17)) box(g, x + 12, cy, 88, 17, 5, 0x28FFFFFF);
				write(g, CATS[i], x + 20, cy + 5, sel ? 0xFFFFFFFF : 0xFF9AA0AE);
			}

			int rx = x + 114, rw = w - 122;
			String head = opened != null ? "← " + opened.name : query.isEmpty() ? "Категория: " + CATS[cat] : "Поиск";
			write(g, head, rx + 2, y + 12, 0xFFFFFFFF);
			scaled(g, opened != null ? opened.desc : query.isEmpty() ? CAT_DESC[cat] : "Все функции", rx + 2, y + 23, 0.75f, 0xFF9AA0AE);
			g.fill(rx, y + 32, rx + rw, y + 33, 0x30FFFFFF);

			g.enableScissor(rx, y + 36, rx + rw, y + h - 8);
			int ry = y + 36 - scroll;
			if (opened != null) {
				for (Opt o : opened.opts) {
					option(g, o, rx, ry, rw, mx, my);
					ry += 26;
				}
			} else if (settingsPage()) {
				for (Opt o : THEME) {
					option(g, o, rx, ry, rw, mx, my);
					ry += 26;
				}
				button(g, "Редактор HUD (двигать и менять размер)", rx, ry, rw, mx, my);
				button(g, "Сбросить расположение HUD", rx, ry + 26, rw, mx, my);
				ry += 52;
				for (int i = 1; i <= 3; i++) {
					button(g, "Загрузить конфиг " + i, rx, ry, rw / 2 - 2, mx, my);
					button(g, "Сохранить в " + i, rx + rw / 2 + 2, ry, rw / 2 - 2, mx, my);
					ry += 26;
				}
			} else {
				for (Mod m : shown()) {
					box(g, rx, ry, rw, 31, 6, inside(mx, my, rx, ry, rw, 31) ? 0x38FFFFFF : 0x1CFFFFFF);
					write(g, m.name, rx + 9, ry + 7, 0xFFFFFFFF);
					scaled(g, m.desc, rx + 9, ry + 19, 0.75f, 0xFF9AA0AE);
					if (!m.opts.isEmpty()) write(g, "⚙", rx + rw - 44, ry + 12, accent());
					m.anim += ((m.on ? 1 : 0) - m.anim) * 0.25f;
					toggle(g, rx + rw - 30, ry + 10, m.anim);
					ry += 35;
				}
			}
			max = Math.max(0, ry + scroll - (y + h - 8));
			g.disableScissor();
			super.extractRenderState(g, mx, my, delta);
		}

		void option(GuiGraphicsExtractor g, Opt o, int rx, int ry, int rw, int mx, int my) {
			box(g, rx, ry, rw, 23, 6, inside(mx, my, rx, ry, rw, 23) ? 0x38FFFFFF : 0x1CFFFFFF);
			write(g, o.name, rx + 9, ry + 8, 0xFFFFFFFF);
			if (o.bool) {
				toggle(g, rx + rw - 30, ry + 6, (float) o.value);
			} else if (o.modes != null) {
				String s = "‹ " + o.text() + " ›";
				write(g, s, rx + rw - width(s) - 8, ry + 8, accent());
			} else {
				int sx = rx + rw - 98;
				box(g, sx, ry + 10, 90, 3, 1, 0xFF4A4F5C);
				int fill = (int) (90 * (o.value - o.min) / (o.max - o.min));
				g.fill(sx, ry + 10, sx + fill, ry + 13, accent());
				box(g, sx + fill - 3, ry + 8, 7, 7, 3, 0xFFFFFFFF);
				write(g, o.text(), sx - width(o.text()) - 8, ry + 8, 0xFF9AA0AE);
			}
		}

		void button(GuiGraphicsExtractor g, String text, int bx, int by, int bw, int mx, int my) {
			box(g, bx, by, bw, 23, 6, inside(mx, my, bx, by, bw, 23) ? accent() & 0xB0FFFFFF : 0x28FFFFFF);
			write(g, text, bx + (bw - width(text)) / 2, by + 8, 0xFFFFFFFF);
		}

		boolean clickOption(Opt o, int rx, int ry, int rw, double mx, double my, int button) {
			if (!inside(mx, my, rx, ry, rw, 23)) return false;
			if (o.bool) {
				o.value = o.on() ? 0 : 1;
			} else if (o.modes != null) {
				o.value = Math.floorMod(o.i() + (button == 1 ? -1 : 1), o.modes.length);
			} else if (mx >= rx + rw - 102) {
				dragOpt = o;
				dragX = rx + rw - 98;
			}
			saveConfig(file("kerovisual"));
			return true;
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			if (super.mouseClicked(event, doubleClick)) return true;
			double mx = event.x(), my = event.y();
			int x = x(), y = y(), w = w(), h = h(), rx = x + 114, rw = w - 122;
			for (int i = 0; i < CATS.length; i++) {
				if (inside(mx, my, x + 12, y + 75 + i * 19, 88, 17)) {
					cat = i;
					opened = null;
					scroll = 0;
					query = "";
					rebuildWidgets();
					return true;
				}
			}
			if (opened != null && inside(mx, my, rx, y + 6, rw, 24)) {
				opened = null;
				scroll = 0;
				return true;
			}
			if (!inside(mx, my, rx, y + 36, rw, h - 44)) return false;
			int ry = y + 36 - scroll;
			if (opened != null) {
				for (Opt o : opened.opts) {
					if (clickOption(o, rx, ry, rw, mx, my, event.button())) return true;
					ry += 26;
				}
			} else if (settingsPage()) {
				for (Opt o : THEME) {
					if (clickOption(o, rx, ry, rw, mx, my, event.button())) return true;
					ry += 26;
				}
				if (inside(mx, my, rx, ry, rw, 23)) {
					Minecraft.getInstance().gui.setScreen(new Editor());
					return true;
				}
				if (inside(mx, my, rx, ry + 26, rw, 23)) {
					for (Hud hud : HUDS) {
						hud.x = hud.defX;
						hud.y = hud.defY;
						hud.size.value = 1;
					}
					saveConfig(file("kerovisual"));
					notice("HUD сброшен");
					return true;
				}
				ry += 52;
				for (int i = 1; i <= 3; i++) {
					if (inside(mx, my, rx, ry, rw / 2 - 2, 23)) {
						notice(loadConfig(file("kerovisual-" + i)) ? "Конфиг загружен" : "Конфиг " + i + " пуст");
						saveConfig(file("kerovisual"));
						return true;
					}
					if (inside(mx, my, rx + rw / 2 + 2, ry, rw / 2 - 2, 23)) {
						saveConfig(file("kerovisual-" + i));
						notice("Сохранено в " + i);
						return true;
					}
					ry += 26;
				}
			} else {
				for (Mod m : shown()) {
					if (inside(mx, my, rx, ry, rw, 31)) {
						boolean gear = event.button() == 1 || inside(mx, my, rx + rw - 50, ry, 18, 31);
						if (gear && !m.opts.isEmpty()) {
							opened = m;
							scroll = 0;
						} else {
							m.on = !m.on;
							notice(m.name + (m.on ? " включено" : " выключено"));
							saveConfig(file("kerovisual"));
						}
						return true;
					}
					ry += 35;
				}
			}
			return false;
		}

		@Override
		public boolean mouseReleased(MouseButtonEvent event) {
			if (dragOpt != null) {
				dragOpt = null;
				saveConfig(file("kerovisual"));
			}
			return super.mouseReleased(event);
		}

		@Override
		public boolean mouseScrolled(double mx, double my, double sx, double sy) {
			scroll = Math.max(0, Math.min(max, scroll - (int) (sy * 18)));
			return true;
		}

		@Override
		public boolean isPauseScreen() {
			return false;
		}
	}

	// ================= редактор HUD =================
	static class Editor extends Screen {
		Hud dragHud;
		double offX, offY;

		Editor() {
			super(Component.literal("HUD"));
		}

		@Override
		public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
		}

		@Override
		public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
			g.fill(0, 0, width, height, 0x60000000);
			g.fill(width / 2, 0, width / 2 + 1, height, 0x30FFFFFF);
			g.fill(0, height / 2, width, height / 2 + 1, 0x30FFFFFF);
			if (dragHud != null) {
				dragHud.x = Math.max(0, Math.min(1, (mx - offX) / width));
				dragHud.y = Math.max(0, Math.min(1, (my - offY) / height));
			}
			if (Minecraft.getInstance().player != null) {
				for (Hud h : HUDS) {
					if (!h.mod.on) continue;
					drawHud(g, h, true);
					if (!h.visible) continue;
					int x = (int) h.px - 1, y = (int) h.py - 1;
					int w = (int) (h.w * h.size.value) + 2, ht = (int) (h.h * h.size.value) + 2;
					int c = h == dragHud || inside(mx, my, x, y, w, ht) ? accent() : 0x60FFFFFF;
					g.fill(x, y, x + w, y + 1, c);
					g.fill(x, y + ht - 1, x + w, y + ht, c);
					g.fill(x, y, x + 1, y + ht, c);
					g.fill(x + w - 1, y, x + w, y + ht, c);
				}
			}
			String help = "Тяните мышью • колесо: размер • ПКМ: сброс • Esc: готово";
			write(g, help, (width - width(help)) / 2, height / 2 - 40, 0xFFFFFFFF);
			super.extractRenderState(g, mx, my, delta);
		}

		Hud under(double mx, double my) {
			for (int i = HUDS.size() - 1; i >= 0; i--) {
				Hud h = HUDS.get(i);
				if (h.mod.on && h.visible && inside(mx, my, h.px, h.py, h.w * h.size.value, h.h * h.size.value)) return h;
			}
			return null;
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			Hud h = under(event.x(), event.y());
			if (h == null) return false;
			if (event.button() == 1) {
				h.x = h.defX;
				h.y = h.defY;
				h.size.value = 1;
			} else {
				dragHud = h;
				offX = event.x() - h.px;
				offY = event.y() - h.py;
			}
			return true;
		}

		@Override
		public boolean mouseReleased(MouseButtonEvent event) {
			dragHud = null;
			saveConfig(file("kerovisual"));
			return true;
		}

		@Override
		public boolean mouseScrolled(double mx, double my, double sx, double sy) {
			Hud h = under(mx, my);
			if (h != null) h.size.set(h.size.value + Math.signum(sy) * 0.1);
			return true;
		}

		@Override
		public void removed() {
			saveConfig(file("kerovisual"));
		}

		@Override
		public boolean isPauseScreen() {
			return false;
		}
	}
}
