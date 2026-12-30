package com.example.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.Options;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.Properties;

public class ExampleModClient implements ClientModInitializer {

	// ================= настройки =================
	static class Opt {
		final String id, name;
		final double min, max, step;
		final String[] modes;
		final boolean bool;
		double value;
		String str;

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
			return step >= 1 ? "" + i() : String.format(Locale.ROOT, step < 0.1 ? "%.2f" : "%.1f", value);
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

	static Opt field(String id, String name, String def) {
		Opt o = new Opt(id, name, 0, 0, 0, 1, null, false);
		o.str = def;
		return o;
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
		boolean visible, mid;

		Hud mid() {
			mid = true;
			return this;
		}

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
	static final String[] CATS = {"Бой", "Визуалы", "Интерфейс", "Косметика", "Утилиты", "Хелпер", "Настройки"};
	static final String[] CAT_DESC = {"Функции для ПвП", "Красота в мире", "Элементы на экране",
			"Украшения вокруг вас", "Помощники", "Сервер и чат", "Тема, HUD и конфиги"};
	static final String[] PARTICLES = {"Звёзды", "Крит", "Магия", "Пламя", "Синее пламя", "Сердца", "Искры", "Снег", "Тотем", "Изумруды", "Цвет темы",
			"KV Искры", "KV Звёзды", "KV Снежинки", "KV Сакура", "KV Светлячки", "KV Бабочки", "KV Ноты", "KV Кристаллы", "KV Сердца"};
	static final int[] COLORS = {0xFFA77BFF, 0xFF28DCA0, 0xFF4C9BFF, 0xFFFF5C7A, 0xFFFFA63D, 0xFFFF77D4};

	static final Opt ACCENT = mode("accent", "Цвет темы", 0, "Фиолетовый", "Мятный", "Синий", "Красный", "Оранжевый", "Розовый");
	static final Opt ALPHA = num("alpha", "Непрозрачность панелей", 65, 20, 95, 5);
	static final Opt ROUND = num("round", "Скругление углов", 5, 0, 8, 1);
	static final Opt SMOOTH = flag("smooth", "Гладкий шрифт", true);
	static final Opt MENU = flag("menu", "Своё главное меню", true);
	static final Opt BACKGROUND = mode("bg", "Фон меню", 0, "Сияние", "Зимняя ночь", "Закат");
	static final Opt[] THEME = {ACCENT, ALPHA, ROUND, SMOOTH, MENU, BACKGROUND};
	static final Style UI = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("modid", "ui")));

	// Бой
	static final Mod HITFX = new Mod(0, "hitfx", "Hit Effect", "Частицы при ударе по цели", true,
			mode("type", "Частицы", 1, PARTICLES), num("count", "Количество", 14, 4, 40, 1), num("power", "Разлёт", 0.6, 0.2, 1.5, 0.1),
			flag("players", "Цели: игроки", true), flag("monsters", "Цели: монстры", true), flag("mobs", "Цели: мирные", true));
	static final Mod HITSOUND = new Mod(0, "hitsound", "Hit Sound", "Звук при попадании", true,
			mode("type", "Звук", 0, "Дзынь", "Стрела", "Щелчок", "Наковальня"), num("vol", "Громкость", 0.6, 0.1, 1, 0.1), num("pitch", "Тон", 1.2, 0.5, 2, 0.1));
	static final Mod MARKER = new Mod(0, "marker", "Hit Marker", "Крестик в прицеле при ударе", true,
			num("len", "Длина", 5, 3, 10, 1), flag("red", "Красный", false));
	static final Mod DAMAGE = new Mod(0, "damage", "Damage Numbers", "Сколько урона вы нанесли", true,
			num("big", "Размер цифр", 1.2, 0.8, 3, 0.2));
	static final Mod ESP = new Mod(0, "esp", "Target ESP", "Подсвечивает цель частицами", true,
			mode("style", "Стиль", 0, "Спираль", "Кольцо", "Двойное"), mode("type", "Частицы", 10, PARTICLES), num("speed", "Скорость", 0.4, 0.1, 1, 0.1));
	static final Mod KILL = new Mod(0, "kill", "Kill Effect", "Эффект, когда цель повержена", true,
			mode("type", "Частицы", 8, PARTICLES), num("count", "Количество", 60, 20, 150, 5), flag("sound", "Звук победы", true));
	// Визуалы
	static final Mod JUMP = new Mod(1, "jump", "Jump Circle", "Кольцо при прыжке", true,
			mode("style", "Вид", 0, "Обычный", "Двойной", "Лотос", "Волна"), mode("type", "Частицы", 10, PARTICLES),
			num("radius", "Максимальный размер", 1.6, 0.5, 3.5, 0.1), num("time", "Длительность", 10, 6, 30, 2), num("count", "Плотность", 32, 12, 72, 4));
	static final Mod BRIGHT = new Mod(1, "bright", "Full Bright", "Светло даже в темноте", false);
	static final Mod CROSS = new Mod(1, "cross", "Custom Crosshair", "Свой прицел поверх обычного", false,
			mode("style", "Стиль", 0, "Точка", "Крест", "Круг"), num("len", "Размер", 3, 1, 8, 1), flag("hide", "Убрать обычный прицел", true));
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
	static final Mod EFFECTS = new Mod(2, "effects", "Potion HUD", "Активные эффекты", true,
			flag("hide", "Прятать значки игры", true));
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

	// ---- новые
	static final Mod COMBO = new Mod(0, "combo", "Hit Counter", "Комбо ударов и дистанция", true);
	static final Mod MACE = new Mod(0, "mace", "Mace Helper", "Готовность булавы и высота", true);
	static final Mod SMASH = new Mod(0, "smash", "Mace Smash", "Эффект удара булавой с высоты", true,
			mode("type", "Частицы", 3, PARTICLES), num("count", "Количество", 60, 20, 150, 5));
	static final Mod HAT = new Mod(1, "hat", "China Hat", "Шляпа из частиц (видно по F5)", false,
			mode("type", "Частицы", 10, PARTICLES), num("radius", "Размер", 0.6, 0.3, 1.2, 0.1));
	static final Mod WEATHER = new Mod(1, "weather", "Weather", "Своя погода только у вас", false,
			mode("type", "Погода", 0, "Ясно", "Дождь / снег"));
	static final Mod PEARL = new Mod(1, "pearl", "Pearl Particles", "След за эндер-жемчугом", true,
			mode("type", "Частицы", 10, PARTICLES));
	static final Mod TOTEMFX = new Mod(1, "totemfx", "Totem Particle", "Эффект при срабатывании тотема", true,
			mode("type", "Частицы", 10, PARTICLES));
	static final Mod USE = new Mod(1, "use", "Use Progress", "Круг при еде, луке и щите", true,
			num("radius", "Радиус", 9, 6, 20, 1));
	static final Mod ISLAND = new Mod(2, "island", "Island", "Остров сверху, растёт в бою", true);
	static final Mod BINDS = new Mod(2, "binds", "Key Binds", "Список ваших клавиш", false);
	static final Mod GPS = new Mod(2, "gps", "GPS Arrow", "Большая стрелка до метки", true);
	static final Mod SAT = new Mod(2, "sat", "Saturation", "Насыщение и голод", false);
	static final Mod TNT = new Mod(2, "tnt", "TNT Timer", "Время до взрыва динамита", true);
	static final Mod FALL = new Mod(2, "fall", "Fall Predictor", "Высота и урон от падения", true);
	static final Mod CORDS = new Mod(4, "cords", "Cord Dropper", "N — отправить координаты в чат", false);
	static final Mod PICKUP = new Mod(4, "pickup", "Item Pickup", "Сообщает о ценном луте", true);
	static final Mod MENTION = new Mod(4, "mention", "Name Mention", "Когда ваш ник пишут в чате", true);
	static final Mod RESPAWN = new Mod(4, "respawn", "Auto Respawn", "Возрождение после смерти", false);
	static final Mod SOUNDS = new Mod(4, "sounds", "Menu Sounds", "Щелчки в меню", true,
			num("vol", "Громкость", 0.3, 0.1, 1, 0.1), num("pitch", "Тон", 1.8, 0.5, 2, 0.1));

	static final Mod FREELOOK = new Mod(4, "freelook", "FreeLook", "Осмотр, пока держите левый Alt", true,
			flag("third", "Вид от 3-го лица", true));
	static final Mod NOHURT = new Mod(4, "nohurt", "No Hurt Cam", "Камера не трясётся от урона", false);
	static final Mod NOOVERLAY = new Mod(4, "nooverlay", "No Overlays", "Без тыквы и тумана портала", false);
	static final Mod NOBOSS = new Mod(4, "noboss", "No Boss Bar", "Скрыть полоску босса", false);
	static final Mod SLOTLOCK = new Mod(4, "slotlock", "Slot Lock", "Не даёт выбросить из слота", false,
			flag("s1", "Слот 1", true), flag("s2", "Слот 2", false), flag("s3", "Слот 3", false), flag("s4", "Слот 4", false),
			flag("s5", "Слот 5", false), flag("s6", "Слот 6", false), flag("s7", "Слот 7", false), flag("s8", "Слот 8", false),
			flag("s9", "Слот 9", false));
	static final Mod FPSBOOST = new Mod(4, "fpsboost", "FPS Boost", "Без теней и облаков", false);
	static final Mod STREAM = new Mod(4, "stream", "Streamer Mode", "Прячет ник и координаты", false);
	static final Mod HAND = new Mod(1, "hand", "View Model", "Положение и размер руки", false,
			num("x", "Вбок", 0, -1, 1, 0.05), num("y", "Вверх", 0, -1, 1, 0.05), num("z", "Вдаль", 0, -1, 1, 0.05),
			num("scale", "Размер", 1, 0.4, 1.6, 0.05));
	static final Mod SWING = new Mod(1, "swing", "Swing Animation", "Своя анимация удара", false,
			mode("style", "Стиль", 1, "Плавная", "Разрез", "Вниз", "Вращение"), num("power", "Сила", 1, 0.3, 1.5, 0.1));
	static final Mod TIME = new Mod(1, "time", "Time Changer", "Своё время суток только у вас", false,
			mode("type", "Время", 2, "Утро", "День", "Закат", "Ночь", "Свой час"), num("hour", "Свой час", 18, 0, 23, 1));
	static final Mod OUTLINE = new Mod(1, "outline", "Block Outline", "Обводка блока под прицелом", false);
	static final Mod HITBOX = new Mod(0, "hitbox", "Custom Hitbox", "Цветной хитбокс цели", false);
	static final Mod RADIUS = new Mod(0, "radius", "Item Radius", "Круг, когда предмет в руке", false,
			num("r", "Радиус", 6, 2, 16, 1));
	static final Mod TAB = new Mod(2, "tab", "Full Tab List", "До 200 игроков в TAB", true);
	static final Mod ITEMCOLOR = new Mod(2, "itemcolor", "Item Color", "Цветные рамки в хотбаре", true);
	static final Mod MASCOT = new Mod(3, "mascot", "Маскот Керо", "Талисман с репликами", true);
	static final Mod SLIP = new Mod(3, "slip", "Slipstream", "Ветер при полёте на элитрах", true,
			mode("type", "Частицы", 10, PARTICLES));
	static final Mod BLINK = new Mod(3, "blink", "Jump Silhouette", "Силуэт на месте прыжка", false,
			mode("type", "Частицы", 10, PARTICLES));
	static final Mod FRIENDS = new Mod(5, "friends", "Friends HUD", "J по игроку — в друзья", true,
			field("list", "Ники через запятую", ""));
	static final Mod ACCEPT = new Mod(5, "accept", "Auto Accept", "Принимать тп от друзей", false);
	static final Mod CHATTIME = new Mod(5, "chattime", "Chat Time", "Время у сообщений сервера", true);
	static final Mod CHATHELP = new Mod(5, "chathelp", "Chat Helper", "Убирает повторы в чате", true);
	static final Mod AUTOCMD = new Mod(5, "autocmd", "Auto Command", "Команда по таймеру", false,
			field("cmd", "Команда", "/"), num("sec", "Каждые, сек", 60, 10, 600, 10));
	static final Mod KEYCMD = new Mod(5, "keycmd", "Key Command", "Команды на клавиши G и H", false,
			field("g", "Клавиша G", "/spawn"), field("h", "Клавиша H", "/home"));
	static final Mod AUTOHEAL = new Mod(5, "autoheal", "Auto Heal", "/heal, когда мало здоровья", false,
			num("hp", "Порог здоровья", 8, 2, 18, 1));
	static final Mod AUTOFIX = new Mod(5, "autofix", "Auto Fix", "/fix all, когда броня ломается", false,
			num("pct", "Порог прочности", 15, 5, 50, 5));
	static final Mod SETHOME = new Mod(5, "sethome", "Set Home", "K — поставить дом", false);

	static final Mod DISCORD = new Mod(4, "discord", "Discord Status", "Активность KeroVisual в Discord", true,
			field("id", "Application ID", ""));

	public static boolean freeActive;
	public static float freeYaw, freePitch;
	static CameraType oldCamera;
	static KeyMapping freeKey;
	static long lastAuto, lastHeal, lastFix, lastAccept, killAt, lastChatAt;
	static String lastChat = "";
	static boolean boosted, oldShadows;
	static CloudStatus oldClouds;
	static int oldBlend;

	static final List<double[]> rings = new ArrayList<>();
	static int combo, comboTicks, lastTotems;
	static double hitDistance;
	static float lastOwnHealth, islandWidth = 90;
	static int[] lastLoot;
	static Hud held;
	static double holdX, holdY, resizeY, resizeFrom;
	static boolean resizing, chatLeft, chatRight;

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
		JUMP.o("type").value = FANCY;
		TRAIL.o("type").value = FANCY + 3;
		AURA.o("type").value = FANCY + 1;
		AMBIENT.o("type").value = FANCY + 4;
		HITFX.o("type").value = FANCY;
		KILL.o("type").value = FANCY + 5;
		registerChatMouse();
		registerMenuButtons();
		Thread discord = new Thread(ExampleModClient::discordLoop, "KeroVisual-Discord");
		discord.setDaemon(true);
		discord.start();
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (MENU.on() && !vanillaTitle && mc.gui.screen() instanceof TitleScreen) mc.gui.setScreen(new KeroTitle());
		});
		loadConfig(file("kerovisual"));
		KeyMapping menuKey = bind("KeroVisual Menu", InputConstants.KEY_RSHIFT);
		KeyMapping pointKey = bind("KeroVisual Point", InputConstants.KEY_B);
		zoomKey = bind("KeroVisual Zoom", InputConstants.KEY_C);
		KeyMapping cordKey = bind("KeroVisual Send Coords", InputConstants.KEY_N);
		registerExtras();

		ClientReceiveMessageEvents.GAME.register((message, overlayMessage) -> {
			if (!overlayMessage) mention(message.getString());
		});
		ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> mention(message.getString()));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (menuKey.consumeClick()) mc.gui.setScreen(new Menu());
			while (pointKey.consumeClick()) {
				if (POINT.on && mc.player != null) {
					point = mc.player.blockPosition();
					notice("Метка поставлена");
				}
			}
			while (cordKey.consumeClick()) {
				if (CORDS.on && mc.player != null) {
					mc.player.connection.sendChat("Мои координаты: " + mc.player.getBlockX() + " "
							+ mc.player.getBlockY() + " " + mc.player.getBlockZ());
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
	static ParticleOptions type(int i) {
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
			case 10 -> new DustParticleOptions(accent() & 0xFFFFFF, 0.8f);
			default -> ParticleTypes.END_ROD;
		};
	}

	static void spawn(Opt particle, double x, double y, double z, double vx, double vy, double vz) {
		Minecraft mc = Minecraft.getInstance();
		if (particle.i() >= FANCY) fancy(particle.i() - FANCY, x, y, z, vx, vy, vz);
		else if (mc.level != null) mc.level.addParticle(type(particle.i()), x, y, z, vx, vy, vz);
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
		if (HITFX.on && wanted(e)) burst(HITFX.o("type"), e, HITFX.o("count").i(), HITFX.o("power").value);
		if (mc.player != null) {
			double dx = e.getX() - mc.player.getX(), dz = e.getZ() - mc.player.getZ();
			hitDistance = Math.sqrt(dx * dx + dz * dz);
			combo++;
			comboTicks = 60;
			if (SMASH.on && mc.player.getMainHandItem().is(Items.MACE) && mc.player.fallDistance > 1.5) {
				burst(SMASH.o("type"), e, SMASH.o("count").i(), 1.4);
				mc.player.playSound(SoundEvents.ANVIL_LAND, 0.5f, 0.7f);
			}
		}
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
			lastLoot = null;
			freeActive = false;
			rings.clear();
			sparks.clear();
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
		if (attacked != null && attacked.isDeadOrDying()) {
			if (KILL.on) {
				burst(KILL.o("type"), attacked, KILL.o("count").i(), 1.0);
				if (KILL.o("sound").on()) p.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1f, 0.6f);
			}
			notice("Цель повержена");
			killAt = System.currentTimeMillis();
			attacked = null;
		}

		boolean ground = p.onGround();
		if (JUMP.on && wasGround && !ground && p.getDeltaMovement().y > 0) {
			rings.add(new double[]{p.getX(), p.getY() + 0.1, p.getZ(), 0});
		}
		if (BLINK.on && wasGround && !ground && p.getDeltaMovement().y > 0) {
			double half = p.getBbWidth() / 2;
			edges(BLINK.o("type"), p.getX() - half, p.getY(), p.getZ() - half, half * 2, p.getBbHeight(), half * 2);
		}
		wasGround = ground;
		jumpRings();
		extras(mc);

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

	static boolean wanted(LivingEntity e) {
		if (e instanceof Player) return HITFX.o("players").on();
		if (e instanceof Enemy) return HITFX.o("monsters").on();
		return HITFX.o("mobs").on();
	}

	static void jumpRings() {
		int life = JUMP.o("time").i(), count = JUMP.o("count").i(), style = JUMP.o("style").i();
		double max = JUMP.o("radius").value;
		for (double[] ring : rings) {
			ring[3]++;
			if (ring[3] % 2 != 0) continue;
			double t = Math.min(1, ring[3] / life), radius = max * (1 - (1 - t) * (1 - t));
			for (int i = 0; i < count; i++) {
				double a = i * Math.PI * 2 / count;
				double r = style == 2 ? radius * (0.75 + 0.35 * Math.abs(Math.cos(a * 3))) : radius;
				double up = style == 3 ? Math.sin(a * 6 + ring[3]) * 0.15 + 0.1 : 0;
				spawn(JUMP.o("type"), ring[0] + Math.cos(a) * r, ring[1] + up, ring[2] + Math.sin(a) * r, 0, 0, 0);
				if (style == 1) spawn(JUMP.o("type"), ring[0] + Math.cos(a) * r * 0.6, ring[1], ring[2] + Math.sin(a) * r * 0.6, 0, 0, 0);
			}
		}
		rings.removeIf(ring -> ring[3] >= life);
	}

	static void extras(Minecraft mc) {
		var p = mc.player;
		if (comboTicks > 0 && --comboTicks == 0) combo = 0;
		if (p.getHealth() < lastOwnHealth) combo = 0;
		lastOwnHealth = p.getHealth();

		int totems = countItem(Items.TOTEM_OF_UNDYING);
		if (TOTEMFX.on && totems < lastTotems && p.getHealth() <= 2f) burst(TOTEMFX.o("type"), p, 90, 1.3);
		lastTotems = totems;

		if (ticks % 5 == 0) {
			Item[] loot = {Items.DIAMOND, Items.EMERALD, Items.NETHERITE_INGOT, Items.ANCIENT_DEBRIS,
					Items.ELYTRA, Items.TOTEM_OF_UNDYING, Items.ENCHANTED_GOLDEN_APPLE};
			boolean first = lastLoot == null;
			if (first) lastLoot = new int[loot.length];
			for (int i = 0; i < loot.length; i++) {
				int n = countItem(loot[i]);
				if (PICKUP.on && !first && n > lastLoot[i]) {
					notice("+" + (n - lastLoot[i]) + " " + new ItemStack(loot[i]).getHoverName().getString());
				}
				lastLoot[i] = n;
			}
		}
		if (RESPAWN.on && p.isDeadOrDying() && ticks % 20 == 0) p.respawn();
		if (WEATHER.on) mc.level.setRainLevel(WEATHER.o("type").i() == 0 ? 0f : 1f);
		if (PEARL.on) {
			for (var e : mc.level.entitiesForRendering()) {
				if (e.getType().getDescriptionId().endsWith("ender_pearl")) {
					spawn(PEARL.o("type"), e.getX(), e.getY(), e.getZ(), 0, 0, 0);
				}
			}
		}
		if (HAT.on && ticks % 3 == 0) {
			double top = p.getY() + p.getBbHeight() + 0.25, size = HAT.o("radius").value;
			for (int layer = 0; layer < 3; layer++) {
				double r = size * (1 - layer * 0.35);
				for (int i = 0; i < 14; i++) {
					double a = i * Math.PI / 7 + layer;
					spawn(HAT.o("type"), p.getX() + Math.cos(a) * r, top + layer * 0.13, p.getZ() + Math.sin(a) * r, 0, 0, 0);
				}
			}
		}
	}

	static void mention(String message) {
		var p = Minecraft.getInstance().player;
		if (!MENTION.on || p == null) return;
		String me = p.getName().getString();
		if (message.contains(me) && !message.startsWith("<" + me + ">")) {
			notice("Вас упомянули в чате");
			p.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8f, 1.6f);
		}
	}

	static void click() {
		var p = Minecraft.getInstance().player;
		if (SOUNDS.on && p != null) {
			p.playSound(SoundEvents.ITEM_PICKUP, (float) SOUNDS.o("vol").value, (float) SOUNDS.o("pitch").value);
		}
	}

	static void combat(Minecraft mc) {
		float health = target.getHealth();
		if (target == attacked && health < lastHealth) {
			damageText = String.format(Locale.ROOT, "-%.1f", lastHealth - health);
			damageTicks = 30;
		}
		lastHealth = health;
		if (ESP.on && health > 0 && mc.player.hasLineOfSight(target)) {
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
		if (w <= 0 || h <= 0) return;
		float s = (float) Minecraft.getInstance().getWindow().getGuiScale();
		int bw = Math.round(w * s), bh = Math.round(h * s), br = Math.min(Math.round(r * s), Math.min(bw, bh) / 2);
		int alpha = color >>> 24;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(1 / s, 1 / s);
		g.fill(0, br, bw, bh - br, color);
		for (int i = 0; i < br; i++) {
			double d = br - i - 0.5;
			double cut = br - Math.sqrt(br * (double) br - d * d);
			int c = (int) Math.ceil(cut);
			g.fill(c, i, bw - c, i + 1, color);
			g.fill(c, bh - i - 1, bw - c, bh - i, color);
			int a = (int) (alpha * (c - cut));
			if (c > 0 && a > 8) {
				int edge = (color & 0xFFFFFF) | (a << 24);
				g.fill(c - 1, i, c, i + 1, edge);
				g.fill(bw - c, i, bw - c + 1, i + 1, edge);
				g.fill(c - 1, bh - i - 1, c, bh - i, edge);
				g.fill(bw - c, bh - i - 1, bw - c + 1, bh - i, edge);
			}
		}
		g.pose().popMatrix();
	}

	static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		box(g, x, y, w, h, ROUND.i(), glass());
	}

	static boolean isIcon(String s) {
		return !s.isEmpty() && s.charAt(0) >= 0xE000 && s.charAt(0) < 0xE100;
	}

	static boolean fontFound;
	static long fontChecked;

	static boolean hasFont() {
		long now = System.currentTimeMillis();
		if (now - fontChecked > 2000) {
			fontChecked = now;
			var resources = Minecraft.getInstance().getResourceManager();
			fontFound = resources.getResource(Identifier.fromNamespaceAndPath("modid", "font/ui.json")).isPresent()
					&& resources.getResource(Identifier.fromNamespaceAndPath("modid", "font/ui.ttf")).isPresent();
		}
		return fontFound;
	}

	static Component text(String s) {
		if (!hasFont()) {
			if (isIcon(s)) {
				char c = s.charAt(0);
				s = c == '\uE000' ? "K" : c == '\uE010' ? "▲" : c == '\uE011' ? "x" : "•";
			}
			return Component.literal(s);
		}
		return SMOOTH.on() || isIcon(s) ? Component.literal(s).withStyle(UI) : Component.literal(s);
	}

	static int width(String s) {
		return Minecraft.getInstance().font.width(text(s));
	}

	static void write(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		g.text(Minecraft.getInstance().font, text(s), x, y, color, false);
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
		for (String[] s : parts) total += width(s[0]) + (isIcon(s[0]) ? 3 : 0) + width(s[1]) + 13;
		total -= 5;
		panel(g, x, 0, total, 17);
		int cx = x + 6;
		for (int i = 0; i < parts.size(); i++) {
			String[] s = parts.get(i);
			if (i > 0) g.fill(cx - 7, 5, cx - 6, 12, 0x40FFFFFF);
			write(g, s[0], cx, 4, isIcon(s[0]) ? accent() : 0xFF9AA0AE);
			cx += width(s[0]) + (isIcon(s[0]) ? 3 : 0);
			write(g, s[1], cx, 4, 0xFFFFFFFF);
			cx += width(s[1]) + 13;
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
		createExtraHud();
		createHelperHud();
		new Hud(WATER, 0, 0, (g, preview) -> {
			Minecraft mc = Minecraft.getInstance();
			List<String[]> parts = new ArrayList<>();
			parts.add(new String[]{"\uE000", "KeroVisual"});
			if (WATER.o("fps").on()) parts.add(new String[]{"\uE008", mc.getFps() + " fps"});
			if (WATER.o("ping").on()) {
				var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
				parts.add(new String[]{"\uE009", (info == null ? 0 : info.getLatency()) + " ms"});
			}
			if (WATER.o("time").on()) {
				LocalTime t = LocalTime.now();
				parts.add(new String[]{"\uE00A", String.format("%02d:%02d", t.getHour(), t.getMinute())});
			}
			return new int[]{bar(g, 0, parts), 17};
		});

		new Hud(COORDS, 0, 0.08, (g, preview) -> {
			var p = Minecraft.getInstance().player;
			List<String[]> parts = new ArrayList<>();
			parts.add(new String[]{"\uE00B", STREAM.on ? "скрыто" : p.getBlockX() + ", " + p.getBlockY() + ", " + p.getBlockZ()});
			if (COORDS.o("dir").on()) parts.add(new String[]{"\uE00C", p.getDirection().getName()});
			if (COORDS.o("bps").on()) parts.add(new String[]{"\uE00D", String.format(Locale.ROOT, "%.1f", speed)});
			return new int[]{bar(g, 0, parts), 16};
		});

		new Hud(INFO, 0, 0.16, (g, preview) -> {
			var p = Minecraft.getInstance().player;
			List<String[]> rows = new ArrayList<>();
			if (INFO.o("session").on()) rows.add(new String[]{"\uE00E", clock((System.currentTimeMillis() - START) / 1000)});
			if (INFO.o("memory").on()) {
				Runtime rt = Runtime.getRuntime();
				rows.add(new String[]{"\uE00F", (rt.totalMemory() - rt.freeMemory()) / 1048576 + " МБ"});
			}
			if (POINT.on && point != null) {
				double dx = point.getX() + 0.5 - p.getX(), dz = point.getZ() + 0.5 - p.getZ();
				double angle = Math.toDegrees(Math.atan2(dz, dx)) - 90 - p.getYRot();
				int dir = (int) Math.floorMod(Math.round(angle / 45), 8L);
				String arrow = new String[]{"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"}[dir];
				rows.add(new String[]{"\uE00B", arrow + " " + (int) Math.sqrt(dx * dx + dz * dz) + " м"});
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
			write(g, "\uE010", 6, 5, accent());
			write(g, "Inventory", 18, 5, 0xFFC8CCD6);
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

	static Hud under(double mx, double my) {
		for (int i = HUDS.size() - 1; i >= 0; i--) {
			Hud h = HUDS.get(i);
			if (h.mod.on && h.visible && inside(mx, my, h.px, h.py, h.w * h.size.value, h.h * h.size.value)) return h;
		}
		return null;
	}

	static void moveTo(Hud h, double left, double top, int sw, int sh) {
		double half = h.mid ? h.w * h.size.value / 2 : 0;
		h.x = Math.max(0, Math.min(1, (left + half) / sw));
		h.y = Math.max(0, Math.min(1, top / sh));
	}

	static void outline(GuiGraphicsExtractor g, Hud h, boolean active) {
		int x = (int) h.px - 2, y = (int) h.py - 2;
		int w = (int) (h.w * h.size.value) + 4, ht = (int) (h.h * h.size.value) + 4;
		int c = active ? accent() : 0x70FFFFFF;
		g.fill(x + 3, y, x + w - 3, y + 1, c);
		g.fill(x + 3, y + ht - 1, x + w - 3, y + ht, c);
		g.fill(x, y + 3, x + 1, y + ht - 3, c);
		g.fill(x + w - 1, y + 3, x + w, y + ht - 3, c);
	}

	static boolean mouseLeft, mouseRight;

	static void registerChatMouse() {
		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			if (!(screen instanceof ChatScreen)) return;
			mouseLeft = mouseRight = false;
			ScreenMouseEvents.allowMouseClick(screen).register((current, event) -> {
				if (under(event.x(), event.y()) == null) return true;
				if (event.button() == 1) mouseRight = true;
				else mouseLeft = true;
				return false;
			});
			ScreenMouseEvents.allowMouseRelease(screen).register((current, event) -> {
				if (event.button() == 1) mouseRight = false;
				else mouseLeft = false;
				return true;
			});
		});
	}

	static void chatDrag(GuiGraphicsExtractor g, Minecraft mc) {
		var window = mc.getWindow();
		double mx = mc.mouseHandler.xpos() * g.guiWidth() / window.getScreenWidth();
		double my = mc.mouseHandler.ypos() * g.guiHeight() / window.getScreenHeight();
		boolean l = mouseLeft, r = mouseRight;
		if ((l && !chatLeft) || (r && !chatRight)) {
			held = under(mx, my);
			if (held != null) {
				holdX = mx - held.px;
				holdY = my - held.py;
				resizing = r;
				resizeY = my;
				resizeFrom = held.size.value;
			}
		}
		if (held != null) {
			if (l || r) {
				if (resizing) held.size.set(resizeFrom + (resizeY - my) / 40);
				else moveTo(held, mx - holdX, my - holdY, g.guiWidth(), g.guiHeight());
			} else {
				held = null;
				saveConfig(file("kerovisual"));
			}
		}
		chatLeft = l;
		chatRight = r;
		for (Hud h : HUDS) {
			if (h.mod.on && h.visible) outline(g, h, h == held || inside(mx, my, h.px, h.py, h.w * h.size.value, h.h * h.size.value));
		}
		String help = "ЛКМ — двигать  •  ПКМ и тянуть вверх/вниз — размер";
		int w = width(help) + 16;
		panel(g, (g.guiWidth() - w) / 2, g.guiHeight() - 62, w, 16);
		write(g, help, (g.guiWidth() - w) / 2 + 8, g.guiHeight() - 58, 0xFFFFFFFF);
	}

	static void chip(GuiGraphicsExtractor g, int y, int w, String icon, String label) {
		panel(g, 0, y, w, 17);
		write(g, icon, 6, y + 4, accent());
		write(g, label, 19, y + 4, 0xFFFFFFFF);
	}

	static int chips(GuiGraphicsExtractor g, String icon, List<String> lines) {
		int w = 40;
		for (String line : lines) w = Math.max(w, width(line) + 26);
		for (int i = 0; i < lines.size(); i++) chip(g, i * 19, w, icon, lines.get(i));
		return w;
	}

	static int[] list(GuiGraphicsExtractor g, String icon, List<String> lines) {
		if (lines.isEmpty()) return null;
		return new int[]{chips(g, icon, lines), lines.size() * 19 - 2};
	}

	static int fallHeight() {
		var mc = Minecraft.getInstance();
		var p = mc.player;
		for (int i = 0; i < 128; i++) {
			if (!mc.level.getBlockState(BlockPos.containing(p.getX(), p.getY() - 0.1 - i, p.getZ())).isAir()) return i;
		}
		return 128;
	}

	static void createExtraHud() {
		new Hud(ISLAND, 0.5, 0.09, (g, preview) -> {
			Minecraft mc = Minecraft.getInstance();
			boolean fight = attacked != null && attackedTicks > 0;
			LocalTime t = LocalTime.now();
			String title = fight ? attacked.getName().getString() : STREAM.on ? "Игрок" : mc.player.getName().getString();
			String side = fight ? String.format(Locale.ROOT, "%.1f HP", attacked.getHealth())
					: String.format("%02d:%02d", t.getHour(), t.getMinute());
			int goal = Math.max(fight ? 150 : 90, width(title) + width(side) + 50);
			islandWidth += (goal - islandWidth) * 0.12f;
			int w = Math.round(islandWidth), h = fight ? 25 : 19;
			box(g, 0, 0, w, h, 9, 0xF0080A10);
			box(g, 4, 3, 13, 13, 6, accent());
			write(g, "\uE000", 6, 5, 0xFFFFFFFF);
			write(g, title, 22, 5, 0xFFFFFFFF);
			write(g, side, w - width(side) - 9, 5, accent());
			if (fight) {
				float part = Math.max(0f, Math.min(1f, attacked.getHealth() / attacked.getMaxHealth()));
				box(g, 22, 18, w - 31, 3, 1, 0x40FFFFFF);
				box(g, 22, 18, (int) ((w - 31) * part), 3, 1, accent());
			}
			return new int[]{w, h};
		}).mid();

		new Hud(BINDS, 0, 0.45, (g, preview) -> {
			List<String> lines = new ArrayList<>();
			lines.add("RShift — меню");
			if (ZOOM.on) lines.add("C — приближение");
			if (POINT.on) lines.add("B — метка");
			if (CORDS.on) lines.add("N — координаты в чат");
			return list(g, "\uE015", lines);
		});

		new Hud(COMBO, 0.6, 0.45, (g, preview) -> {
			if (combo == 0 && !preview) return null;
			List<String> lines = new ArrayList<>();
			lines.add("Комбо " + combo + "  •  " + String.format(Locale.ROOT, "%.1f м", hitDistance));
			return list(g, "\uE001", lines);
		});

		new Hud(GPS, 0.5, 0.25, (g, preview) -> {
			var p = Minecraft.getInstance().player;
			if (point == null && !preview) return null;
			double dx = point == null ? 0 : point.getX() + 0.5 - p.getX();
			double dz = point == null ? -25 : point.getZ() + 0.5 - p.getZ();
			float angle = (float) Math.toRadians(Math.toDegrees(Math.atan2(dz, dx)) - 90 - p.getYRot());
			g.pose().pushMatrix();
			g.pose().translate(25, 13);
			g.pose().rotate(angle);
			g.pose().scale(3, 3);
			write(g, "\uE010", -width("\uE010") / 2, -4, accent());
			g.pose().popMatrix();
			String dist = (int) Math.sqrt(dx * dx + dz * dz) + " м";
			write(g, dist, 25 - width(dist) / 2, 28, 0xFFFFFFFF);
			return new int[]{50, 38};
		}).mid();

		new Hud(MACE, 0.3, 0.58, (g, preview) -> {
			var p = Minecraft.getInstance().player;
			if (!p.getMainHandItem().is(Items.MACE) && !preview) return null;
			int ready = (int) (p.getAttackStrengthScale(0f) * 100);
			List<String> lines = new ArrayList<>();
			lines.add(ready >= 100 ? "Булава готова" : "Булава " + ready + "%");
			if (p.fallDistance > 1.5) lines.add(String.format(Locale.ROOT, "Падение %.1f м", (double) p.fallDistance));
			return list(g, "\uE001", lines);
		});

		new Hud(FALL, 0.5, 0.68, (g, preview) -> {
			var p = Minecraft.getInstance().player;
			boolean falling = !p.onGround() && p.getDeltaMovement().y < -0.6;
			if (!falling && !preview) return null;
			int height = fallHeight();
			int damage = Math.max(0, (int) Math.ceil(p.fallDistance + height - 3));
			List<String> lines = new ArrayList<>();
			lines.add("До земли " + height + " м  •  урон ~" + damage);
			return list(g, "\uE012", lines);
		}).mid();

		new Hud(TNT, 0.3, 0.2, (g, preview) -> {
			Minecraft mc = Minecraft.getInstance();
			List<String> lines = new ArrayList<>();
			for (var e : mc.level.entitiesForRendering()) {
				if (e instanceof PrimedTnt tnt && lines.size() < 4) {
					lines.add(String.format(Locale.ROOT, "TNT %.1f с", tnt.getFuse() / 20.0));
				}
			}
			if (lines.isEmpty() && preview) lines.add("TNT 4.0 с");
			return list(g, "\uE014", lines);
		});

		new Hud(SAT, 0.72, 0.8, (g, preview) -> {
			var food = Minecraft.getInstance().player.getFoodData();
			List<String> lines = new ArrayList<>();
			lines.add(String.format(Locale.ROOT, "Насыщение %.1f  •  голод %d", food.getSaturationLevel(), food.getFoodLevel()));
			return list(g, "\uE012", lines);
		});
	}

	static void useRing(GuiGraphicsExtractor g, Minecraft mc, int cx, int cy) {
		var p = mc.player;
		if (!USE.on || !p.isUsingItem()) return;
		int total = p.getUseItem().getUseDuration(p);
		if (total <= 0) return;
		int full = p.getUseItem().is(Items.BOW) ? 20 : total > 200 ? 0 : total;
		float part = full == 0 ? 1f : Math.min(1f, p.getTicksUsingItem() / (float) full);
		int radius = USE.o("radius").i();
		for (int i = 0; i < 40; i++) {
			double a = -Math.PI / 2 + i * Math.PI / 20;
			int x = cx + (int) Math.round(Math.cos(a) * radius), y = cy + (int) Math.round(Math.sin(a) * radius);
			box(g, x - 1, y - 1, 2, 2, 1, i < part * 40 ? accent() : 0x60FFFFFF);
		}
	}

	static void key(GuiGraphicsExtractor g, String name, boolean down, int x, int y, int w, int h, String sub) {
		box(g, x, y, w, h, ROUND.i(), down ? accent() : glass());
		int ty = sub.isEmpty() ? y + (h - 8) / 2 : y + 3;
		write(g, name, x + (w - width(name)) / 2, ty, 0xFFFFFFFF);
		if (!sub.isEmpty()) scaled(g, sub, x + (w - width(sub) * 0.7f) / 2, y + 13, 0.7f, 0xFFB0B4C0);
	}

	static void drawHud(GuiGraphicsExtractor g, Hud hud, boolean preview) {
		float s = (float) hud.size.value;
		double left = hud.x * g.guiWidth() - (hud.mid ? hud.w * s / 2 : 0);
		float px = (float) Math.max(2, Math.min(left, g.guiWidth() - hud.w * s - 2));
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

		boolean chat = mc.gui.screen() instanceof ChatScreen;
		drawSparks(g, mc);
		for (Hud hud : HUDS) if (hud.mod.on) drawHud(g, hud, chat);

		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
		if (chat) chatDrag(g, mc);
		else held = null;
		useRing(g, mc, cx, cy);
		if (ITEMCOLOR.on) itemFrames(g, mc, cx);
		if (NOTIFY.on && now < noteUntil) {
			int w = width(note) + 26, top = ISLAND.on ? 52 : 24;
			panel(g, cx - w / 2, top, w, 18);
			box(g, cx - w / 2 + 7, top + 6, 6, 6, 3, accent());
			write(g, note, cx - w / 2 + 18, top + 5, 0xFFFFFFFF);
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

	// ================= новые функции =================
	static void registerExtras() {
		freeKey = bind("KeroVisual FreeLook", InputConstants.KEY_LALT);
		KeyMapping friendKey = bind("KeroVisual Friend", InputConstants.KEY_J);
		KeyMapping homeKey = bind("KeroVisual Home", InputConstants.KEY_K);
		KeyMapping cmdG = bind("KeroVisual Command 1", InputConstants.KEY_G);
		KeyMapping cmdH = bind("KeroVisual Command 2", InputConstants.KEY_H);
		ClientTickEvents.START_CLIENT_TICK.register(mc -> slotLock(mc));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.player == null || mc.level == null) return;
			while (friendKey.consumeClick()) toggleFriend(mc);
			while (homeKey.consumeClick()) if (SETHOME.on) send("/sethome");
			while (cmdG.consumeClick()) if (KEYCMD.on) send(KEYCMD.o("g").str);
			while (cmdH.consumeClick()) if (KEYCMD.on) send(KEYCMD.o("h").str);
			helpers(mc);
		});
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlayMessage) -> overlayMessage || !repeated(message.getString()));
		ClientReceiveMessageEvents.MODIFY_GAME.register((message, overlayMessage) -> overlayMessage ? message : stamp(message));
		ClientReceiveMessageEvents.GAME.register((message, overlayMessage) -> {
			if (!overlayMessage) autoAccept(message.getString());
		});
		ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> autoAccept(message.getString()));
	}

	static void send(String text) {
		var p = Minecraft.getInstance().player;
		if (p == null || text == null) return;
		text = text.trim();
		if (text.isEmpty() || text.equals("/")) return;
		if (text.startsWith("/")) p.connection.sendCommand(text.substring(1));
		else p.connection.sendChat(text);
	}

	static List<String> friends() {
		List<String> list = new ArrayList<>();
		for (String name : FRIENDS.o("list").str.split(",")) {
			if (!name.trim().isEmpty()) list.add(name.trim());
		}
		return list;
	}

	static void toggleFriend(Minecraft mc) {
		if (!FRIENDS.on || !(mc.hitResult instanceof EntityHitResult r) || !(r.getEntity() instanceof Player other)) return;
		String name = other.getName().getString();
		List<String> list = friends();
		boolean removed = list.remove(name);
		if (!removed) list.add(name);
		FRIENDS.o("list").str = String.join(",", list);
		saveConfig(file("kerovisual"));
		notice(removed ? name + " удалён из друзей" : name + " добавлен в друзья");
	}

	static boolean repeated(String message) {
		if (!CHATHELP.on || message.isBlank()) return false;
		long now = System.currentTimeMillis();
		boolean same = message.equals(lastChat) && now - lastChatAt < 10000;
		lastChat = message;
		lastChatAt = now;
		return same;
	}

	static Component stamp(Component message) {
		if (!CHATTIME.on) return message;
		LocalTime t = LocalTime.now();
		return Component.empty().append(Component.literal(String.format("§7[%02d:%02d] §r", t.getHour(), t.getMinute()))).append(message);
	}

	static void autoAccept(String message) {
		if (!ACCEPT.on) return;
		String lower = message.toLowerCase(Locale.ROOT);
		if (!lower.contains("телепорт") && !lower.contains("tpa")) return;
		for (String name : friends()) {
			if (lower.contains(name.toLowerCase(Locale.ROOT)) && System.currentTimeMillis() - lastAccept > 3000) {
				lastAccept = System.currentTimeMillis();
				send("/tpaccept");
				notice("Принят телепорт от " + name);
				return;
			}
		}
	}

	static void slotLock(Minecraft mc) {
		if (!SLOTLOCK.on || mc.player == null || mc.gui.screen() != null) return;
		int slot = mc.player.getInventory().getSelectedSlot();
		if (!SLOTLOCK.o("s" + (slot + 1)).on()) return;
		while (mc.options.keyDrop.consumeClick()) notice("Слот " + (slot + 1) + " заблокирован");
	}

	static void edges(Opt particle, double x, double y, double z, double dx, double dy, double dz) {
		for (int i = 0; i <= 6; i++) {
			double t = i / 6.0;
			for (int a = 0; a < 2; a++) {
				for (int b = 0; b < 2; b++) {
					spawn(particle, x + t * dx, y + a * dy, z + b * dz, 0, 0, 0);
					spawn(particle, x + a * dx, y + t * dy, z + b * dz, 0, 0, 0);
					spawn(particle, x + a * dx, y + b * dy, z + t * dz, 0, 0, 0);
				}
			}
		}
	}

	static final Opt DUST = mode("type", "Частицы", 10, PARTICLES);

	static void helpers(Minecraft mc) {
		var p = mc.player;
		var options = mc.options;
		long now = System.currentTimeMillis();

		boolean look = FREELOOK.on && freeKey.isDown();
		if (look && !freeActive) {
			freeYaw = p.getYRot();
			freePitch = p.getXRot();
			oldCamera = options.getCameraType();
			if (FREELOOK.o("third").on()) options.setCameraType(CameraType.THIRD_PERSON_BACK);
			freeActive = true;
		} else if (!look && freeActive) {
			freeActive = false;
			if (oldCamera != null) options.setCameraType(oldCamera);
		}

		if (!AUTOCMD.on) lastAuto = 0;
		else if (lastAuto == 0) lastAuto = now;
		else if (now - lastAuto > AUTOCMD.o("sec").i() * 1000L) {
			lastAuto = now;
			send(AUTOCMD.o("cmd").str);
		}
		if (AUTOHEAL.on && p.getHealth() > 0 && p.getHealth() <= AUTOHEAL.o("hp").i() && now - lastHeal > 10000) {
			lastHeal = now;
			send("/heal");
		}
		if (AUTOFIX.on && now - lastFix > 60000) {
			for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				ItemStack stack = p.getItemBySlot(slot);
				if (!stack.isDamageableItem() || stack.getMaxDamage() == 0) continue;
				if (100 * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage() < AUTOFIX.o("pct").i()) {
					lastFix = now;
					send("/fix all");
					break;
				}
			}
		}

		if (FPSBOOST.on && !boosted) {
			oldShadows = options.entityShadows().get();
			oldClouds = options.cloudStatus().get();
			oldBlend = options.biomeBlendRadius().get();
			options.entityShadows().set(false);
			options.cloudStatus().set(CloudStatus.OFF);
			options.biomeBlendRadius().set(0);
			boosted = true;
		} else if (!FPSBOOST.on && boosted) {
			options.entityShadows().set(oldShadows);
			options.cloudStatus().set(oldClouds);
			options.biomeBlendRadius().set(oldBlend);
			boosted = false;
		}

		if (SLIP.on && p.isFallFlying() && ticks % 2 == 0) {
			double yaw = Math.toRadians(p.getYRot());
			for (int side = -1; side <= 1; side += 2) {
				spawn(SLIP.o("type"), p.getX() + Math.cos(yaw) * side, p.getY() + 0.4, p.getZ() + Math.sin(yaw) * side, 0, 0, 0);
			}
		}
		if (OUTLINE.on && ticks % 4 == 0 && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			BlockPos pos = hit.getBlockPos();
			edges(DUST, pos.getX() - 0.01, pos.getY() - 0.01, pos.getZ() - 0.01, 1.02, 1.02, 1.02);
		}
		if (HITBOX.on && target != null && ticks % 3 == 0) {
			double half = target.getBbWidth() / 2;
			edges(DUST, target.getX() - half, target.getY(), target.getZ() - half, half * 2, target.getBbHeight(), half * 2);
		}
		if (RADIUS.on && ticks % 6 == 0 && !p.getMainHandItem().isEmpty()) {
			double r = RADIUS.o("r").value;
			for (int i = 0; i < 48; i++) {
				double a = i * Math.PI / 24;
				spawn(DUST, p.getX() + Math.cos(a) * r, p.getY() + 0.15, p.getZ() + Math.sin(a) * r, 0, 0, 0);
			}
		}
	}

	static void frame(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		g.fill(x, y, x + size, y + 1, color);
		g.fill(x, y + size - 1, x + size, y + size, color);
		g.fill(x, y, x + 1, y + size, color);
		g.fill(x + size - 1, y, x + size, y + size, color);
	}

	static void itemFrames(GuiGraphicsExtractor g, Minecraft mc, int cx) {
		for (int i = 0; i < 9; i++) {
			ItemStack s = mc.player.getInventory().getItem(i);
			int color = s.is(Items.TOTEM_OF_UNDYING) ? 0xFFFFE14D
					: s.is(Items.ENCHANTED_GOLDEN_APPLE) ? 0xFFFF55FF
					: s.is(Items.GOLDEN_APPLE) ? 0xFFFFA500
					: s.is(Items.ENDER_PEARL) ? 0xFF2FE0C0
					: s.is(Items.MACE) ? 0xFFB9C4D8 : 0;
			if (color != 0) frame(g, cx - 90 + i * 20 + 1, g.guiHeight() - 20, 18, color);
		}
	}

	static void createHelperHud() {
		new Hud(FRIENDS, 1, 0.58, (g, preview) -> {
			Minecraft mc = Minecraft.getInstance();
			List<String> lines = new ArrayList<>();
			for (String name : friends()) {
				boolean online = mc.getConnection() != null && mc.getConnection().getPlayerInfo(name) != null;
				if (lines.size() < 6) lines.add((online ? "§a● " : "§8● ") + "§r" + name);
			}
			if (lines.isEmpty() && preview) lines.add("§a● §rДруг");
			return list(g, "\uE012", lines);
		});

		new Hud(MASCOT, 0.15, 0.42, (g, preview) -> {
			Minecraft mc = Minecraft.getInstance();
			var p = mc.player;
			long now = System.currentTimeMillis();
			String say = null;
			if (now - killAt < 3000) say = "Красавчик!";
			else if (p.getHealth() <= 6) say = "Осторожно!";
			else if (attackedTicks > 85) say = "Вжух!";
			else if (now % 30000 < 5000) {
				say = switch ((int) (now / 30000 % 4)) {
					case 0 -> "играй — кайфуй";
					case 1 -> STREAM.on ? "Привет!" : "Привет, " + p.getName().getString() + "!";
					case 2 -> "Не забудь попить воды";
					default -> "Я Керо :3";
				};
			}
			int y = 3 + (int) Math.round(Math.sin(now / 450.0) * 2);
			box(g, 4, y, 10, 12, 3, accent());
			box(g, 22, y, 10, 12, 3, accent());
			box(g, 7, y + 3, 4, 5, 2, 0xFFFF9EC4);
			box(g, 25, y + 3, 4, 5, 2, 0xFFFF9EC4);
			box(g, 1, y + 6, 34, 28, 12, accent());
			box(g, 5, y + 11, 26, 19, 8, 0xFF151827);
			boolean blink = now % 3200 < 140;
			for (int eye = 10; eye <= 21; eye += 11) {
				if (blink) {
					g.fill(eye, y + 18, eye + 5, y + 19, 0xFFFFFFFF);
				} else {
					box(g, eye, y + 15, 5, 7, 2, 0xFFFFFFFF);
					box(g, eye + 2, y + 17, 2, 3, 1, 0xFF151827);
				}
			}
			box(g, 16, y + 23, 4, 2, 1, 0xFFFF9EC4);
			box(g, 6, y + 31, 8, 6, 3, accent());
			box(g, 22, y + 31, 8, 6, 3, accent());
			int w = 36;
			if (say != null) {
				int bubble = width(say) + 14;
				box(g, 40, 3, bubble, 18, 8, 0xF0FFFFFF);
				box(g, 37, 14, 6, 6, 2, 0xF0FFFFFF);
				write(g, say, 47, 8, 0xFF151827);
				w = 40 + bubble;
			}
			return new int[]{w, 42};
		});
	}

	// ================= для миксинов =================
	public static boolean turnFree(double yaw, double pitch) {
		if (!freeActive) return false;
		freeYaw += (float) yaw * 0.15f;
		freePitch = Math.max(-90f, Math.min(90f, freePitch + (float) pitch * 0.15f));
		return true;
	}

	public static void hand(PoseStack pose, HumanoidArm arm) {
		if (!HAND.on) return;
		int side = arm == HumanoidArm.RIGHT ? 1 : -1;
		pose.translate(side * (float) HAND.o("x").value, (float) HAND.o("y").value, -(float) HAND.o("z").value);
		float scale = (float) HAND.o("scale").value;
		pose.scale(scale, scale, scale);
	}

	public static boolean swing(PoseStack pose, HumanoidArm arm, float attack) {
		if (!SWING.on) return false;
		int side = arm == HumanoidArm.RIGHT ? 1 : -1;
		float power = (float) SWING.o("power").value;
		float wave = (float) Math.sin(Math.sqrt(attack) * Math.PI);
		int style = SWING.o("style").i();
		if (style == 0) {
			pose.mulPose(Axis.YP.rotationDegrees(side * 45));
			pose.mulPose(Axis.XP.rotationDegrees(wave * -45 * power));
			pose.mulPose(Axis.YP.rotationDegrees(side * -45));
		} else if (style == 1) {
			pose.mulPose(Axis.YP.rotationDegrees(side * 45));
			pose.mulPose(Axis.ZP.rotationDegrees(side * wave * -60 * power));
			pose.mulPose(Axis.XP.rotationDegrees(wave * -35 * power));
			pose.mulPose(Axis.YP.rotationDegrees(side * -45));
		} else if (style == 2) {
			pose.translate(0f, wave * -0.15f * power, 0f);
			pose.mulPose(Axis.XP.rotationDegrees(wave * -100 * power));
		} else {
			pose.mulPose(Axis.XP.rotationDegrees(attack * -360));
		}
		return true;
	}

	public static boolean hideCrosshair() {
		return CROSS.on && CROSS.o("hide").on();
	}

	public static boolean hideEffects() {
		return EFFECTS.on && EFFECTS.o("hide").on();
	}

	public static boolean hideOverlays() {
		return NOOVERLAY.on;
	}

	public static boolean noHurtCam() {
		return NOHURT.on;
	}

	public static boolean hideBoss() {
		return NOBOSS.on;
	}

	public static long tabLimit(long original) {
		return TAB.on ? 200L : original;
	}

	public static long time(long original) {
		if (!TIME.on) return original;
		long wanted = switch (TIME.o("type").i()) {
			case 0 -> 500L;
			case 1 -> 6000L;
			case 2 -> 12500L;
			case 3 -> 18000L;
			default -> Math.floorMod(TIME.o("hour").i() - 6, 24) * 1000L;
		};
		return original - Math.floorMod(original, 24000L) + wanted;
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
				for (Opt o : m.opts) {
					// в новой версии частицы один раз заменяются на красивые
					if (o.id.equals("type") && !m.id.equals("hitsound") && !props.containsKey("v5")) continue;
					String key = "opt." + m.id + "." + o.id;
					if (o.str != null) o.str = props.getProperty(key, o.str);
					else o.set(number(props, key, o.value));
				}
			}
			accounts = props.getProperty("accounts", accounts);
			nick = props.getProperty("nick", nick);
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
				for (Opt o : m.opts) props.setProperty("opt." + m.id + "." + o.id, o.str != null ? o.str : "" + o.value);
			}
			for (Opt o : THEME) props.setProperty("theme." + o.id, "" + o.value);
			for (Hud h : HUDS) {
				props.setProperty("hud." + h.mod.id + ".x", "" + h.x);
				props.setProperty("hud." + h.mod.id + ".y", "" + h.y);
			}
			props.setProperty("v5", "1");
			props.setProperty("accounts", accounts);
			props.setProperty("nick", nick);
			props.store(out, "KeroVisual");
		} catch (Exception e) {
			notice("Не удалось сохранить конфиг");
		}
	}

	static boolean inside(double mx, double my, double x, double y, double w, double h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	static void toggle(GuiGraphicsExtractor g, int x, int y, float anim) {
		box(g, x, y, 22, 11, 5, anim > 0.5f ? accent() : 0xFF3A3F4E);
		box(g, x + 2 + Math.round(11 * anim), y + 2, 7, 7, 3, 0xFFFFFFFF);
	}

	static int alpha(int color, int a) {
		return (color & 0xFFFFFF) | (a << 24);
	}

	// ================= меню =================
	static class Menu extends Screen {
		static int cat = 0;
		static final String[] ICONS = {"\uE001", "\uE002", "\uE003", "\uE004", "\uE005", "\uE014", "\uE006"};
		Mod popup;
		Opt dragOpt;
		EditBox search, input;
		Opt editing;
		int dragX, scroll, max, popScroll, popMax;
		String query = "";
		float pill = -1;
		final long openedAt = System.currentTimeMillis();

		Menu() {
			super(Component.literal("KeroVisual"));
		}

		int w() {
			return Math.min(480, width - 10);
		}

		int h() {
			return Math.min(276, height - 10);
		}

		int x() {
			return (width - w()) / 2;
		}

		int y() {
			return (height - h()) / 2;
		}

		int catY(int i) {
			return y() + 68 + i * 21 + (i == CATS.length - 1 ? 14 : 0);
		}

		int popW() {
			return 236;
		}

		int popH() {
			return Math.min(h() - 24, 40 + (popup.opts.size() + 1) * 26);
		}

		@Override
		protected void init() {
			search = new EditBox(font, -500, -500, 100, 10, Component.literal("Поиск"));
			search.setResponder(s -> {
				query = s.toLowerCase(Locale.ROOT);
				popup = null;
				scroll = 0;
			});
			addRenderableWidget(search);
			input = new EditBox(font, -500, -530, 100, 10, Component.literal("Ввод"));
			input.setMaxLength(128);
			input.setResponder(value -> {
				if (editing != null) {
					editing.str = value;
					saveConfig(file("kerovisual"));
				}
			});
			addRenderableWidget(input);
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
			return query.isEmpty() && cat == CATS.length - 1;
		}

		@Override
		public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
			long now = System.currentTimeMillis();
			int x = x(), y = y(), w = w(), h = h();
			g.fillGradient(0, 0, width, height, alpha(accent(), 0x55), 0x30000008);
			for (int i = 0; i < 70; i++) {
				int sx = (int) Math.floorMod(i * 97 + (long) (Math.sin(now / 900.0 + i) * 9), (long) width);
				int sy = (int) Math.floorMod(i * 53 + now / (28 + i % 5 * 9), (long) height);
				box(g, sx, sy, 1 + i % 3, 1 + i % 3, 2, alpha(0xFFFFFF, 40 + i % 4 * 35));
			}
			float open = Math.min(1f, (now - openedAt) / 180f);
			float scale = 0.92f + 0.08f * (1 - (1 - open) * (1 - open));
			g.pose().pushMatrix();
			g.pose().translate(width / 2f, height / 2f);
			g.pose().scale(scale, scale);
			g.pose().translate(-width / 2f, -height / 2f);

			box(g, x - 3, y - 3, w + 6, h + 6, 15, alpha(accent(), 0x30));
			box(g, x, y, w, h, 12, 0xF00E111B);
			box(g, x + 5, y + 5, 108, h - 10, 9, 0xFF161A29);

			box(g, x + 13, y + 12, 22, 22, 7, accent());
			scaled(g, "\uE000", x + 17, y + 16, 1.6f, 0xFFFFFFFF);
			write(g, "KeroVisual", x + 40, y + 14, 0xFFFFFFFF);
			scaled(g, "версия 4.0", x + 40, y + 25, 0.75f, accent());

			box(g, x + 11, y + 41, 96, 17, 6, search.isFocused() ? 0x38FFFFFF : 0x18FFFFFF);
			write(g, "\uE007", x + 16, y + 45, 0xFF9AA0AE);
			String typed = search.getValue();
			String caret = search.isFocused() && now / 500 % 2 == 0 ? "|" : "";
			write(g, typed.isEmpty() && !search.isFocused() ? "Поиск..." : trim(typed, 70) + caret, x + 29, y + 45,
					typed.isEmpty() ? 0xFF6E7486 : 0xFFFFFFFF);

			scaled(g, "ФУНКЦИИ", x + 14, y + 62, 0.7f, 0xFF5E6478);
			scaled(g, "ИНСТРУМЕНТЫ", x + 14, catY(CATS.length - 1) - 9, 0.7f, 0xFF5E6478);
			if (pill < 0) pill = catY(cat);
			pill += (catY(cat) - pill) * 0.3f;
			if (query.isEmpty()) box(g, x + 10, Math.round(pill), 98, 19, 6, accent());
			for (int i = 0; i < CATS.length; i++) {
				int cy = catY(i);
				boolean sel = i == cat && query.isEmpty();
				if (!sel && inside(mx, my, x + 10, cy, 98, 19)) box(g, x + 10, cy, 98, 19, 6, 0x20FFFFFF);
				write(g, ICONS[i], x + 17, cy + 5, sel ? 0xFFFFFFFF : accent());
				write(g, CATS[i], x + 32, cy + 5, sel ? 0xFFFFFFFF : 0xFFB4B9C8);
			}

			int rx = x + 121, rw = w - 129;
			write(g, query.isEmpty() ? ICONS[cat] : "\uE007", rx + 2, y + 13, accent());
			scaled(g, query.isEmpty() ? CATS[cat] : "Поиск", rx + 17, y + 11, 1.3f, 0xFFFFFFFF);
			String sub = query.isEmpty() ? CAT_DESC[cat] : "Найдено: " + shown().size();
			scaled(g, sub, rx + rw - width(sub) * 0.75f - 2, y + 15, 0.75f, 0xFF8A90A2);
			g.fillGradient(rx, y + 28, rx + rw, y + 29, alpha(accent(), 0xC0), alpha(accent(), 0x20));

			int hx = popup == null ? mx : -1000, hy = popup == null ? my : -1000;
			g.enableScissor(rx, y + 34, rx + rw, y + h - 8);
			int ry = y + 34 - scroll;
			if (settingsPage()) {
				for (Opt o : THEME) {
					option(g, o, rx, ry, rw, hx, hy);
					ry += 26;
				}
				button(g, "Редактор HUD (или просто откройте чат)", rx, ry, rw, hx, hy);
				button(g, "Сбросить расположение HUD", rx, ry + 26, rw, hx, hy);
				ry += 52;
				for (int i = 1; i <= 3; i++) {
					button(g, "Загрузить конфиг " + i, rx, ry, rw / 2 - 2, hx, hy);
					button(g, "Сохранить в " + i, rx + rw / 2 + 2, ry, rw / 2 - 2, hx, hy);
					ry += 26;
				}
			} else {
				List<Mod> mods = shown();
				int cw = (rw - 7) / 2;
				for (int i = 0; i < mods.size(); i++) {
					Mod m = mods.get(i);
					int bx = rx + (i % 2) * (cw + 5), by = y + 34 - scroll + (i / 2) * 39;
					if (by > y + h || by + 34 < y + 30) continue;
					boolean hover = inside(hx, hy, bx, by, cw, 34);
					box(g, bx, by, cw, 34, 7, hover ? 0xFF262B3F : 0xFF191D2C);
					if (m.on) box(g, bx + 1, by + 9, 2, 16, 1, accent());
					write(g, m.name, bx + 9, by + 7, m.on ? 0xFFFFFFFF : 0xFFC3C7D4);
					scaled(g, trim(m.desc, (int) ((cw - 30) / 0.72f)), bx + 9, by + 21, 0.72f, 0xFF7D8397);
					m.anim += ((m.on ? 1 : 0) - m.anim) * 0.25f;
					toggle(g, bx + cw - 28, by + 6, m.anim);
					if (!m.opts.isEmpty()) write(g, "\uE006", bx + cw - 17, by + 21, hover ? accent() : 0xFF6E7486);
				}
				ry += (mods.size() + 1) / 2 * 39;
			}
			max = Math.max(0, ry + scroll - (y + h - 8));
			g.disableScissor();
			if (max > 0) {
				int track = h - 42, size = Math.max(20, track * track / (track + max));
				box(g, x + w - 6, y + 34 + (track - size) * scroll / max, 3, size, 1, alpha(accent(), 0xB0));
			}
			if (popup != null) popupWindow(g, mx, my);
			g.pose().popMatrix();
			super.extractRenderState(g, mx, my, delta);
		}

		void popupWindow(GuiGraphicsExtractor g, int mx, int my) {
			int pw = popW(), ph = popH(), px = (width - pw) / 2, py = (height - ph) / 2;
			box(g, x(), y(), w(), h(), 12, 0xB0000000);
			box(g, px - 2, py - 2, pw + 4, ph + 4, 12, alpha(accent(), 0x50));
			box(g, px, py, pw, ph, 10, 0xFF141827);
			write(g, popup.name, px + 12, py + 11, 0xFFFFFFFF);
			write(g, "\uE011", px + pw - 20, py + 11, 0xFF9AA0AE);
			g.fill(px + 8, py + 27, px + pw - 8, py + 28, 0x30FFFFFF);
			popMax = Math.max(0, (popup.opts.size() + 1) * 26 - (ph - 38));
			g.enableScissor(px + 7, py + 33, px + pw - 7, py + ph - 5);
			int ry = py + 33 - popScroll;
			box(g, px + 8, ry, pw - 16, 23, 6, 0x1CFFFFFF);
			write(g, "Включено", px + 17, ry + 7, 0xFFFFFFFF);
			toggle(g, px + pw - 38, ry + 6, popup.on ? 1 : 0);
			for (Opt o : popup.opts) {
				ry += 26;
				option(g, o, px + 8, ry, pw - 16, mx, my);
			}
			g.disableScissor();
		}

		String trim(String s, int limit) {
			if (width(s) <= limit) return s;
			while (!s.isEmpty() && width(s + "…") > limit) s = s.substring(0, s.length() - 1);
			return s + "…";
		}

		void option(GuiGraphicsExtractor g, Opt o, int rx, int ry, int rw, int mx, int my) {
			box(g, rx, ry, rw, 23, 6, inside(mx, my, rx, ry, rw, 23) ? 0x30FFFFFF : 0x16FFFFFF);
			write(g, o.name, rx + 9, ry + 7, 0xFFFFFFFF);
			if (o.str != null) {
				int bx = rx + rw - 106;
				box(g, bx, ry + 4, 100, 15, 5, editing == o ? 0x50FFFFFF : 0x22FFFFFF);
				String value = o.str;
				while (width(value) > 86) value = value.substring(1);
				String caret = editing == o && System.currentTimeMillis() / 500 % 2 == 0 ? "|" : "";
				write(g, value + caret, bx + 5, ry + 7, 0xFFFFFFFF);
			} else if (o.bool) {
				toggle(g, rx + rw - 30, ry + 6, (float) o.value);
			} else if (o.modes != null) {
				String s = "‹ " + o.text() + " ›";
				write(g, s, rx + rw - width(s) - 8, ry + 7, accent());
			} else {
				int sx = rx + rw - 82;
				box(g, sx, ry + 10, 72, 3, 1, 0xFF3A3F4E);
				int fill = (int) (72 * (o.value - o.min) / (o.max - o.min));
				box(g, sx, ry + 10, fill, 3, 1, accent());
				box(g, sx + fill - 4, ry + 7, 9, 9, 4, 0xFFFFFFFF);
				scaled(g, o.text(), sx - width(o.text()) * 0.75f - 8, ry + 8, 0.75f, 0xFF9AA0AE);
			}
		}

		void button(GuiGraphicsExtractor g, String label, int bx, int by, int bw, int mx, int my) {
			box(g, bx, by, bw, 23, 6, inside(mx, my, bx, by, bw, 23) ? accent() : 0xFF1F2436);
			write(g, label, bx + (bw - width(label)) / 2, by + 7, 0xFFFFFFFF);
		}

		boolean clickOption(Opt o, int rx, int ry, int rw, double mx, double my, int button) {
			if (!inside(mx, my, rx, ry, rw, 23)) return false;
			if (o.str != null) {
				editing = o;
				input.setValue(o.str);
				setFocused(input);
				click();
				return true;
			}
			if (o.bool) {
				o.value = o.on() ? 0 : 1;
			} else if (o.modes != null) {
				o.value = Math.floorMod(o.i() + (button == 1 ? -1 : 1), o.modes.length);
			} else if (mx >= rx + rw - 88) {
				dragOpt = o;
				dragX = rx + rw - 82;
				o.set(o.min + (mx - dragX) / 72.0 * (o.max - o.min));
			}
			click();
			saveConfig(file("kerovisual"));
			return true;
		}

		void flip(Mod m) {
			m.on = !m.on;
			click();
			notice(m.name + (m.on ? " включено" : " выключено"));
			saveConfig(file("kerovisual"));
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			double mx = event.x(), my = event.y();
			int x = x(), y = y(), w = w(), h = h(), rx = x + 121, rw = w - 129;
			editing = null;
			if (popup != null) {
				int pw = popW(), ph = popH(), px = (width - pw) / 2, py = (height - ph) / 2;
				if (!inside(mx, my, px, py, pw, ph) || inside(mx, my, px + pw - 28, py + 4, 24, 22)) {
					popup = null;
					click();
					return true;
				}
				if (!inside(mx, my, px, py + 33, pw, ph - 38)) return true;
				int ry = py + 33 - popScroll;
				if (inside(mx, my, px + 8, ry, pw - 16, 23)) {
					flip(popup);
					return true;
				}
				for (Opt o : popup.opts) {
					ry += 26;
					if (clickOption(o, px + 8, ry, pw - 16, mx, my, event.button())) return true;
				}
				return true;
			}
			if (inside(mx, my, x + 11, y + 41, 96, 17)) {
				setFocused(search);
				return true;
			}
			setFocused(null);
			for (int i = 0; i < CATS.length; i++) {
				if (inside(mx, my, x + 10, catY(i), 98, 19)) {
					cat = i;
					search.setValue("");
					scroll = 0;
					click();
					return true;
				}
			}
			if (!inside(mx, my, rx, y + 34, rw, h - 42)) return false;
			int ry = y + 34 - scroll;
			if (settingsPage()) {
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
				List<Mod> mods = shown();
				int cw = (rw - 7) / 2;
				for (int i = 0; i < mods.size(); i++) {
					Mod m = mods.get(i);
					int bx = rx + (i % 2) * (cw + 5), by = y + 34 - scroll + (i / 2) * 39;
					if (!inside(mx, my, bx, by, cw, 34)) continue;
					boolean gear = event.button() == 1 || inside(mx, my, bx + cw - 24, by + 18, 24, 16);
					if (gear) {
						popup = m;
						popScroll = 0;
						click();
					} else {
						flip(m);
					}
					return true;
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
			return true;
		}

		@Override
		public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
			if (dragOpt != null) dragOpt.set(dragOpt.min + (event.x() - dragX) / 72.0 * (dragOpt.max - dragOpt.min));
			return true;
		}

		@Override
		public boolean mouseScrolled(double mx, double my, double sx, double sy) {
			if (popup != null) popScroll = Math.max(0, Math.min(popMax, popScroll - (int) (sy * 20)));
			else scroll = Math.max(0, Math.min(max, scroll - (int) (sy * 26)));
			return true;
		}

		@Override
		public boolean isPauseScreen() {
			return false;
		}
	}

	// ================= главное меню =================
	static boolean vanillaTitle;

	static void background(GuiGraphicsExtractor g, int w, int h) {
		long now = System.currentTimeMillis();
		int style = BACKGROUND.i();
		if (style == 0) {
			g.fillGradient(0, 0, w, h, 0xFF050818, 0xFF101C36);
			for (int x = 0; x < w; x += 4) {
				int top = (int) (h * 0.18 + Math.sin(x / 55.0 + now / 1700.0) * 22 + Math.sin(x / 23.0 - now / 900.0) * 7);
				int color = x < w / 2 ? 0x32F5B0 : 0x9A6BFF;
				g.fillGradient(x, top, x + 4, top + 34, color, 0x70000000 | color);
				g.fillGradient(x, top + 34, x + 4, top + 100, 0x70000000 | color, color);
			}
		} else if (style == 1) {
			g.fillGradient(0, 0, w, h, 0xFF0A1330, 0xFF35598C);
			box(g, w - 96, 26, 48, 48, 24, 0x30FFFFFF);
			box(g, w - 90, 32, 36, 36, 18, 0xFFF3F6FF);
		} else {
			g.fillGradient(0, 0, w, h * 2 / 3, 0xFF1B0B3A, 0xFFFF7A45);
			g.fillGradient(0, h * 2 / 3, w, h, 0xFF24093D, 0xFF0B0314);
			int r = h / 5;
			box(g, w / 2 - r, h * 2 / 3 - r * 2 + 10, r * 2, r * 2, r, 0xFFFFC845);
			for (int i = 0; i < 6; i++) {
				int y = h * 2 / 3 - r + 10 + i * r / 6;
				g.fill(w / 2 - r, y, w / 2 + r, y + 1 + i / 2, 0xFFE0635A);
			}
			g.fill(0, h * 2 / 3, w, h, 0xFF17062B);
			for (int i = 0; i < 9; i++) {
				double t = (i + (now % 1200) / 1200.0) / 9;
				int y = h * 2 / 3 + (int) (t * t * h / 3);
				g.fill(0, y, w, y + 1, 0x80FF4FD8);
			}
			for (int x = w / 2 % 40; x < w; x += 40) g.fill(x, h * 2 / 3, x + 1, h, 0x50FF4FD8);
		}
		if (style != 2) {
			for (int x = 0; x < w; x += 3) {
				int back = (int) (h * 0.22 + Math.abs((x % 170) - 85) * -0.5 + 34);
				int front = (int) (h * 0.14 + Math.abs(((x + 60) % 120) - 60) * -0.45 + 20);
				g.fill(x, h - back, x + 3, h, 0xFF14233F);
				g.fill(x, h - front, x + 3, h, 0xFF0A1122);
			}
		}
		for (int i = 0; i < 80; i++) {
			int x = (int) Math.floorMod(i * 137L + (style == 1 ? (long) (Math.sin(now / 800.0 + i) * 8) : 0), (long) w);
			int y = style == 1 ? (int) Math.floorMod(i * 71 + now / (22 + i % 5 * 8), (long) h)
					: (int) Math.floorMod(i * 71L, (long) Math.max(1, h / 2));
			int size = style == 1 ? 1 + i % 3 : 1;
			box(g, x, y, size, size, 1, 0xFFFFFF | ((60 + (i * 29 + (int) (now / 12)) % 160) << 24));
		}
	}

	static class KeroTitle extends Screen {
		static final String[] ITEMS = {"Одиночная игра", "Сетевая игра", "Аккаунты", "Настройки игры", "Сменить фон", "Обычное меню", "Выйти из игры"};
		final float[] glow = new float[ITEMS.length];

		KeroTitle() {
			super(Component.literal("KeroVisual"));
		}

		int top() {
			return height / 2 - 62;
		}

		@Override
		public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
			background(g, width, height);
		}

		@Override
		public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
			float big = 3f;
			scaled(g, "KeroVisual", width / 2f - width("KeroVisual") * big / 2, top() - 52, big, 0xFFFFFFFF);
			String motto = "играй — кайфуй";
			write(g, motto, (width - width(motto)) / 2, top() - 18, accent());
			for (int i = 0; i < ITEMS.length; i++) {
				int x = width / 2 - 95, y = top() + i * 25;
				glow[i] += ((inside(mx, my, x, y, 190, 21) ? 1 : 0) - glow[i]) * 0.2f;
				int grow = Math.round(glow[i] * 6);
				box(g, x - grow, y, 190 + grow * 2, 21, 7, 0xC0101526);
				if (glow[i] > 0.05f) box(g, x - grow, y, 190 + grow * 2, 21, 7, alpha(accent(), (int) (glow[i] * 210)));
				write(g, ITEMS[i], (width - width(ITEMS[i])) / 2, y + 6, 0xFFFFFFFF);
			}
			write(g, "Фон: " + BACKGROUND.text(), 6, height - 14, 0xC0FFFFFF);
			String who = "Ник: " + Minecraft.getInstance().getUser().getName();
			write(g, who, width - width(who) - 6, height - 14, 0xFFFFFFFF);
			super.extractRenderState(g, mx, my, delta);
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			Minecraft mc = Minecraft.getInstance();
			for (int i = 0; i < ITEMS.length; i++) {
				if (!inside(event.x(), event.y(), width / 2 - 95, top() + i * 25, 190, 21)) continue;
				if (i == 0) mc.gui.setScreen(new SelectWorldScreen(this));
				else if (i == 1) mc.gui.setScreen(new JoinMultiplayerScreen(this));
				else if (i == 2) mc.gui.setScreen(new KeroAccounts(this));
				else if (i == 3) openOptions(this);
				else if (i == 4) {
					BACKGROUND.value = (BACKGROUND.i() + 1) % BACKGROUND.modes.length;
					saveConfig(file("kerovisual"));
				} else if (i == 5) {
					vanillaTitle = true;
					mc.gui.setScreen(new TitleScreen());
				} else {
					mc.stop();
				}
				return true;
			}
			return false;
		}

		@Override
		public boolean shouldCloseOnEsc() {
			return false;
		}
	}

	static void openOptions(Screen parent) {
		Minecraft mc = Minecraft.getInstance();
		for (var constructor : OptionsScreen.class.getConstructors()) {
			Class<?>[] types = constructor.getParameterTypes();
			Object[] args = new Object[types.length];
			for (int i = 0; i < types.length; i++) {
				if (types[i] == Screen.class) args[i] = parent;
				else if (types[i] == Options.class) args[i] = mc.options;
				else if (types[i] == boolean.class) args[i] = false;
			}
			try {
				mc.gui.setScreen((Screen) constructor.newInstance(args));
				return;
			} catch (Exception ignored) {
			}
		}
		vanillaTitle = true;
		mc.gui.setScreen(new TitleScreen());
	}

	// ================= аккаунты (ники без лицензии) =================
	static String accounts = "", nick = "";
	static User originalUser;
	static Object originalProfile;
	static boolean nickRestored;

	static boolean setUser(User user, Object profile) {
		Minecraft mc = Minecraft.getInstance();
		try {
			for (var field : Minecraft.class.getDeclaredFields()) {
				if (field.getType() == User.class) {
					field.setAccessible(true);
					field.set(mc, user);
				}
			}
			try {
				var future = Minecraft.class.getDeclaredField("profileFuture");
				future.setAccessible(true);
				future.set(mc, profile);
			} catch (NoSuchFieldException ignored) {
			}
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	static void rememberOriginal() {
		if (originalUser != null) return;
		originalUser = Minecraft.getInstance().getUser();
		try {
			var future = Minecraft.class.getDeclaredField("profileFuture");
			future.setAccessible(true);
			originalProfile = future.get(Minecraft.getInstance());
		} catch (Exception ignored) {
		}
	}

	static boolean useNick(String name) {
		rememberOriginal();
		UUID id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
		for (var constructor : User.class.getConstructors()) {
			Class<?>[] types = constructor.getParameterTypes();
			Object[] args = new Object[types.length];
			int strings = 0;
			for (int i = 0; i < types.length; i++) {
				if (types[i] == String.class) args[i] = strings++ == 0 ? name : "0";
				else if (types[i] == UUID.class) args[i] = id;
				else if (types[i] == Optional.class) args[i] = Optional.empty();
				else if (types[i].isEnum()) args[i] = types[i].getEnumConstants()[0];
			}
			try {
				if (setUser((User) constructor.newInstance(args), CompletableFuture.completedFuture(null))) {
					nick = name;
					saveConfig(file("kerovisual"));
					return true;
				}
			} catch (Exception ignored) {
			}
		}
		return false;
	}

	static List<String> nicks() {
		List<String> list = new ArrayList<>();
		for (String name : accounts.split(",")) if (!name.isEmpty()) list.add(name);
		return list;
	}

	static void addButton(Screen screen, String label, int x, int y, Runnable action) {
		try {
			var method = Screen.class.getDeclaredMethod("addRenderableWidget", GuiEventListener.class);
			method.setAccessible(true);
			method.invoke(screen, Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, 110, 20).build());
		} catch (Exception ignored) {
		}
	}

	static void registerMenuButtons() {
		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			boolean title = screen instanceof TitleScreen;
			if (!title && !(screen instanceof SelectWorldScreen) && !(screen instanceof JoinMultiplayerScreen)) return;
			addButton(screen, "Ник: " + client.getUser().getName(), 5, 5,
					() -> client.gui.setScreen(new KeroAccounts(screen)));
			if (title) {
				addButton(screen, "Меню Kero", 5, 28, () -> {
					vanillaTitle = false;
					MENU.value = 1;
					saveConfig(file("kerovisual"));
					client.gui.setScreen(new KeroTitle());
				});
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!nickRestored && mc.gui.screen() != null && mc.level == null) {
				nickRestored = true;
				if (!nick.isEmpty()) useNick(nick);
			}
		});
	}

	static class KeroAccounts extends Screen {
		final Screen parent;
		EditBox input;
		String message = "Ники работают в одиночной игре и на серверах без лицензии";

		KeroAccounts(Screen parent) {
			super(Component.literal("Accounts"));
			this.parent = parent;
		}

		@Override
		protected void init() {
			input = new EditBox(font, width / 2 - 95, 40, 130, 18, Component.literal("Ник"));
			input.setMaxLength(16);
			addRenderableWidget(input);
		}

		@Override
		public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
			background(g, width, height);
		}

		void row(GuiGraphicsExtractor g, String label, int x, int y, int w, int mx, int my, boolean selected) {
			box(g, x, y, w, 19, 6, selected ? accent() : inside(mx, my, x, y, w, 19) ? 0xF02A3048 : 0xD0101526);
			write(g, label, x + (w - width(label)) / 2, y + 5, 0xFFFFFFFF);
		}

		@Override
		public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
			scaled(g, "Аккаунты", width / 2f - width("Аккаунты"), 10, 2f, 0xFFFFFFFF);
			row(g, "Добавить", width / 2 + 40, 40, 58, mx, my, false);
			write(g, message, (width - width(message)) / 2, 63, 0xFFD0D4E0);
			String now = Minecraft.getInstance().getUser().getName();
			List<String> list = nicks();
			for (int i = 0; i < list.size(); i++) {
				row(g, list.get(i), width / 2 - 95, 76 + i * 22, 165, mx, my, list.get(i).equals(now));
				row(g, "x", width / 2 + 74, 76 + i * 22, 24, mx, my, false);
			}
			row(g, "Аккаунт из лаунчера", width / 2 - 95, height - 52, 193, mx, my, nick.isEmpty());
			row(g, "Назад", width / 2 - 95, height - 28, 193, mx, my, false);
			super.extractRenderState(g, mx, my, delta);
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			if (super.mouseClicked(event, doubleClick)) return true;
			double mx = event.x(), my = event.y();
			List<String> list = nicks();
			if (inside(mx, my, width / 2 + 40, 40, 58, 19)) {
				String name = input.getValue().trim();
				if (!name.matches("[A-Za-z0-9_]{3,16}")) message = "Ник: 3–16 латинских букв, цифр или _";
				else if (list.size() >= 6) message = "Не больше 6 ников";
				else {
					if (!list.contains(name)) list.add(name);
					accounts = String.join(",", list);
					message = useNick(name) ? "Теперь вы " + name : "Не получилось сменить ник";
					input.setValue("");
				}
				return true;
			}
			for (int i = 0; i < list.size(); i++) {
				if (inside(mx, my, width / 2 - 95, 76 + i * 22, 165, 19)) {
					message = useNick(list.get(i)) ? "Теперь вы " + list.get(i) : "Не получилось сменить ник";
					return true;
				}
				if (inside(mx, my, width / 2 + 74, 76 + i * 22, 24, 19)) {
					list.remove(i);
					accounts = String.join(",", list);
					saveConfig(file("kerovisual"));
					return true;
				}
			}
			if (inside(mx, my, width / 2 - 95, height - 52, 193, 19)) {
				if (originalUser != null && setUser(originalUser, originalProfile)) message = "Аккаунт из лаунчера";
				nick = "";
				saveConfig(file("kerovisual"));
				return true;
			}
			if (inside(mx, my, width / 2 - 95, height - 28, 193, 19)) {
				onClose();
				return true;
			}
			return false;
		}

		@Override
		public void onClose() {
			Minecraft.getInstance().gui.setScreen(parent);
		}
	}

	// ================= свои частицы =================
	static final int FANCY = 11;
	static final String[] SHAPES = {"\uE017", "\uE018", "\uE019", "\uE01A", "\uE01B", "\uE01C", "\uE01D", "\uE01E", "\uE012"};
	static final int[][] PALETTE = {
			{0xFFFFFF, 0xC9A7FF, 0x8FE3FF}, {0xFFE27A, 0xFFB86B, 0xFFF4C2}, {0xE8F6FF, 0xA9DCFF, 0xFFFFFF},
			{0xFFB7D5, 0xFF8FC0, 0xFFE0EC}, {0xC8FF7A, 0x7AFFC4, 0xFFF38A}, {0x7AB8FF, 0xC48BFF, 0x6CF0E0},
			{0xFF8AE2, 0x8AD1FF, 0xB6FF8A}, {0x6FF3FF, 0xB48CFF, 0xFF8FD8}, {0xFF5C8A, 0xFF8FB1, 0xFFC2D4}};
	static final List<Spark> sparks = new ArrayList<>();

	static class Spark {
		double x, y, z, vx, vy, vz, phase;
		long born;
		float life, size;
		int shape, color;
	}

	static void fancy(int shape, double x, double y, double z, double vx, double vy, double vz) {
		if (sparks.size() >= 450) sparks.remove(0);
		Spark s = new Spark();
		s.x = x;
		s.y = y;
		s.z = z;
		s.vx = vx;
		s.vy = vy;
		s.vz = vz;
		s.shape = Math.max(0, Math.min(SHAPES.length - 1, shape));
		s.phase = Math.random() * Math.PI * 2;
		s.born = System.currentTimeMillis();
		s.life = 14 + (float) Math.random() * 18;
		s.size = 0.11f + (float) Math.random() * 0.09f;
		s.color = PALETTE[s.shape][(int) (Math.random() * 3)];
		sparks.add(s);
	}

	static double cameraValue(Object camera, String name, double fallback) {
		try {
			var field = Camera.class.getDeclaredField(name);
			field.setAccessible(true);
			return ((Number) field.get(camera)).doubleValue();
		} catch (Exception e) {
			return fallback;
		}
	}

	static void drawSparks(GuiGraphicsExtractor g, Minecraft mc) {
		if (sparks.isEmpty()) return;
		long now = System.currentTimeMillis();
		sparks.removeIf(s -> now - s.born > s.life * 50);
		var p = mc.player;
		double cx = p.getX(), cy = p.getEyeY(), cz = p.getZ();
		double yaw = p.getYRot(), pitch = p.getXRot(), fov = mc.options.fov().get();
		try {
			for (var field : GameRenderer.class.getDeclaredFields()) {
				if (field.getType() != Camera.class) continue;
				field.setAccessible(true);
				Object camera = field.get(mc.gameRenderer);
				var position = Camera.class.getDeclaredField("position");
				position.setAccessible(true);
				var at = (net.minecraft.world.phys.Vec3) position.get(camera);
				cx = at.x;
				cy = at.y;
				cz = at.z;
				yaw = cameraValue(camera, "yRot", yaw);
				pitch = cameraValue(camera, "xRot", pitch);
				fov = cameraValue(camera, "fov", fov);
				break;
			}
		} catch (Exception ignored) {
		}
		double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
		double sa = Math.sin(a), ca = Math.cos(a), sb = Math.sin(b), cb = Math.cos(b);
		int w = g.guiWidth(), h = g.guiHeight();
		double focal = h / 2.0 / Math.tan(Math.toRadians(fov) / 2);
		for (Spark s : sparks) {
			double t = (now - s.born) / 50.0;
			double move = (1 - Math.pow(0.9, t)) / 0.1;
			double fall = s.shape == 2 || s.shape == 3 ? -0.012 : s.shape == 8 || s.shape == 6 ? 0.014 : 0.003;
			double sway = s.shape >= 2 && s.shape <= 6 ? Math.sin(t / 5 + s.phase) * 0.08 : 0;
			double dx = s.x + s.vx * move + sway - cx;
			double dy = s.y + s.vy * move + fall * t - cy;
			double dz = s.z + s.vz * move + sway - cz;
			double depth = -dx * sa * cb - dy * sb + dz * ca * cb;
			if (depth < 0.6 || depth > 28) continue;
			double sx = w / 2.0 + (-dx * ca - dz * sa) / depth * focal;
			double sy = h / 2.0 - (-dx * sa * sb + dy * cb + dz * ca * sb) / depth * focal;
			if (sx < -20 || sy < -20 || sx > w + 20 || sy > h + 20) continue;
			double part = t / s.life;
			double fade = Math.max(0, Math.min(1, Math.min(part * 6, (1 - part) * 2.5)));
			float scale = (float) Math.min(3.5, s.size * focal / depth / 7);
			float flap = s.shape == 5 ? (float) (0.45 + 0.55 * Math.abs(Math.sin(t * 0.8 + s.phase))) : 1f;
			float turn = s.shape == 2 || s.shape == 3 ? (float) (t / 14 + s.phase) : s.shape == 0 ? (float) (t / 20) : 0f;
			String glyph = hasFont() ? SHAPES[s.shape] : "✦";
			g.pose().pushMatrix();
			g.pose().translate((float) sx, (float) sy);
			g.pose().rotate(turn);
			g.pose().scale(scale * flap, scale);
			int half = width(glyph) / 2;
			g.pose().pushMatrix();
			g.pose().scale(1.9f, 1.9f);
			write(g, glyph, -half, -4, s.color | ((int) (8 + 55 * fade) << 24));
			g.pose().popMatrix();
			write(g, glyph, -half, -4, s.color | ((int) (8 + 245 * fade) << 24));
			g.pose().popMatrix();
		}
	}

	// ================= активность в Discord =================
	static void discordSend(RandomAccessFile pipe, int op, String json) throws IOException {
		byte[] body = json.getBytes(StandardCharsets.UTF_8);
		ByteBuffer out = ByteBuffer.allocate(8 + body.length).order(ByteOrder.LITTLE_ENDIAN);
		out.putInt(op).putInt(body.length).put(body);
		pipe.write(out.array());
		byte[] head = new byte[8];
		pipe.readFully(head);
		int length = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getInt(4);
		if (length < 0 || length > 65536) throw new IOException("bad reply");
		pipe.readFully(new byte[length]);
	}

	static void discordLoop() {
		RandomAccessFile pipe = null;
		String connected = "";
		while (true) {
			try {
				String id = DISCORD.o("id").str.trim();
				if (id.isEmpty()) id = "1587714122982756417";
				boolean wanted = DISCORD.on && id.matches("[0-9]{15,22}");
				if (pipe != null && (!wanted || !id.equals(connected))) {
					pipe.close();
					pipe = null;
				}
				if (wanted) {
					if (pipe == null) {
						for (int i = 0; i < 10 && pipe == null; i++) {
							try {
								pipe = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw");
							} catch (IOException ignored) {
							}
						}
						if (pipe != null) {
							discordSend(pipe, 0, "{\"v\":1,\"client_id\":\"" + id + "\"}");
							connected = id;
						}
					}
					if (pipe != null) {
						discordSend(pipe, 1, "{\"cmd\":\"SET_ACTIVITY\",\"args\":{\"pid\":" + ProcessHandle.current().pid()
								+ ",\"activity\":{\"details\":\"Играет с KeroVisual\",\"state\":\"играй — кайфуй\","
								+ "\"timestamps\":{\"start\":" + START / 1000 + "},"
								+ "\"assets\":{\"large_image\":\"logo\",\"large_text\":\"KeroVisual\"}}},"
								+ "\"nonce\":\"" + System.nanoTime() + "\"}");
					}
				}
			} catch (Exception e) {
				try {
					if (pipe != null) pipe.close();
				} catch (IOException ignored) {
				}
				pipe = null;
			}
			try {
				Thread.sleep(15000);
			} catch (InterruptedException e) {
				return;
			}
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
			if (dragHud != null) moveTo(dragHud, mx - offX, my - offY, width, height);
			if (Minecraft.getInstance().player != null) {
				for (Hud h : HUDS) {
					if (!h.mod.on) continue;
					drawHud(g, h, true);
					if (h.visible) outline(g, h, h == dragHud);
				}
			}
			String help = "Тяните мышью • колесо: размер • ПКМ: сброс • Esc: готово";
			write(g, help, (width - width(help)) / 2, height / 2 - 40, 0xFFFFFFFF);
			super.extractRenderState(g, mx, my, delta);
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
