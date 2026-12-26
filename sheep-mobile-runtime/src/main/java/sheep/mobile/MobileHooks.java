package sheep.mobile;

import com.badlogic.gdx.files.FileHandle;
import sheep.api.core.SheepApiRuntime;
import sheep.loader.api.GameHooks;
import sheep.loader.mixin.AndroidMixinTargets;
import sheep.mobile.mixin.AndroidMixinRuntime;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Static entry points called by DEX wrappers injected into the game. Handler
 * names and parameter order match the desktop {@code SheepHooks} class, so the
 * same hook schedule drives both runtimes. Every public method is fail-safe.
 */
public final class MobileHooks {
    private static final String AA_GAME = "aoc/kingdoms/lukasz/jakowski/AA_Game";
    private static final String FILE_MANAGER = "aoc/kingdoms/lukasz/jakowski/FileManager";
    private static final String CALENDAR = "aoc/kingdoms/lukasz/jakowski/Game_Calendar";
    private static final String GAME_THREAD = "aoc/kingdoms/lukasz/jakowski/GameThreads/GameThread";
    private static final String SAVE_GAME = "aoc/kingdoms/lukasz/jakowski/SaveLoad/SaveGameManager";
    private static final String LOAD_SAVED = "aoc/kingdoms/lukasz/menus/LoadSave/Menu_LoadSavedGame";
    private static final String MENU = "aoc/kingdoms/lukasz/menu/Menu";
    private static final String MAP_SCENARIOS = "aoc/kingdoms/lukasz/map/map/MapScenarios";
    private static final String NEW_GAME = "aoc/kingdoms/lukasz/menus/NewGame/NewGame";
    private static final String LOAD_FILE_DESC = "(Ljava/lang/String;)Lcom/badlogic/gdx/files/FileHandle;";

    private static volatile MobilePlatform platform;
    private static volatile Object activity;
    private static volatile boolean permissionRequested;

    private MobileHooks() {
    }

    /** Dispatches translated Android Mixin hooks at a fixed DEX wrapper call site. */
    private static void dispatchMixin(String owner, String name, String desc, String phase,
                                      Object target, Object... args) {
        try {
            AndroidMixinRuntime.dispatch(owner, name, desc, phase, target, args);
        } catch (Throwable ignored) {
        }
    }

    /** Test hook: install a fake or custom platform. */
    public static void setPlatform(MobilePlatform p) {
        platform = p;
    }

    /** Current Android Activity (set by the AndroidLauncher.onCreate wrapper). */
    public static Object activity() {
        return activity;
    }

    static MobilePlatform platform() {
        MobilePlatform p = platform;
        if (p != null) {
            return p;
        }
        try {
            Class<?> c = Class.forName("sheep.mobile.AndroidPlatform");
            p = (MobilePlatform) c.getDeclaredConstructor().newInstance();
            platform = p;
            return p;
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // Mobile-only lifecycle
    // ------------------------------------------------------------------

    /** Injected after AndroidLauncher.onCreate(Bundle). */
    public static void onLauncherCreated(Object launcher) {
        activity = launcher;
        try {
            MobilePlatform p = platform();
            if (p == null) {
                return;
            }
            if (!p.hasStoragePermission(launcher)) {
                if (!permissionRequested) {
                    permissionRequested = true;
                    p.requestStoragePermission(launcher);
                }
            } else {
                p.logcat("INFO", "Sheep Mobile: storage permission granted");
            }
        } catch (Throwable t) {
            try {
                MobilePlatform p = platform();
                if (p != null) {
                    p.logcat("WARN", "onLauncherCreated failed: " + t);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public static void onGameCreate() {
        try {
            MobilePlatform p = platform();
            if (p == null) {
                return;
            }
            SheepMobileRuntime.getOrBoot(p, activity, com.badlogic.gdx.Gdx.files);
            dispatchMixin(AA_GAME, "create", "()V", AndroidMixinTargets.PHASE_HEAD, null);
        } catch (Throwable t) {
            try {
                MobilePlatform p = platform();
                if (p != null) {
                    p.logcat("ERROR", "onGameCreate failed: " + t);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public static void onGameReady() {
        try {
            SheepMobileRuntime rt = SheepMobileRuntime.get();
            if (rt != null) {
                rt.handleGameReady();
            }
        } catch (Throwable ignored) {
        }
        dispatchMixin(AA_GAME, "create", "()V", AndroidMixinTargets.PHASE_RETURN, null);
    }

    public static void onFrame() {
        try {
            SheepMobileRuntime rt = SheepMobileRuntime.get();
            if (rt != null) {
                rt.handleFrame();
            }
        } catch (Throwable ignored) {
        }
        dispatchMixin(AA_GAME, "render", "()V", AndroidMixinTargets.PHASE_RETURN, null);
    }

    public static void onDispose() {
        dispatchMixin(AA_GAME, "dispose", "()V", AndroidMixinTargets.PHASE_HEAD, null);
        try {
            SheepMobileRuntime rt = SheepMobileRuntime.get();
            if (rt != null) {
                rt.handleDispose();
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------
    // Events forwarded through GameHooks (same names/args as desktop)
    // ------------------------------------------------------------------

    public static void onTurnBefore(int days) {
        dispatchMixin(CALENDAR, "nextDays", "(I)V", AndroidMixinTargets.PHASE_HEAD, null, Integer.valueOf(days));
        try {
            GameHooks.fire(GameHooks.TURN_BEFORE, days);
        } catch (Throwable ignored) {
        }
    }

    public static void onTurnAfter(int days) {
        try {
            GameHooks.fire(GameHooks.TURN_AFTER, days);
        } catch (Throwable ignored) {
        }
        dispatchMixin(CALENDAR, "nextDays", "(I)V", AndroidMixinTargets.PHASE_RETURN, null, Integer.valueOf(days));
    }

    public static void onDateChanged() {
        try {
            GameHooks.fire(GameHooks.DATE_CHANGED);
        } catch (Throwable ignored) {
        }
        try {
            Class<?> cal = Class.forName("aoc.kingdoms.lukasz.jakowski.Game_Calendar", false,
                    MobileHooks.class.getClassLoader());
            int turn = readStaticInt(cal, "TURN_ID", -1);
            int day = readStaticInt(cal, "currentDay", -1);
            int month = readStaticInt(cal, "currentMonth", -1);
            int year = readStaticInt(cal, "currentYear", -1);
            SheepApiRuntime.onDateChanged(turn, day, month, year);
        } catch (Throwable ignored) {
        }
        dispatchMixin(CALENDAR, "updateDateNextTurn", "()V", AndroidMixinTargets.PHASE_RETURN, null);
    }

    public static void onMonthChanged() {
        try {
            GameHooks.fire(GameHooks.MONTH_CHANGED);
        } catch (Throwable ignored) {
        }
        try {
            SheepApiRuntime.onMonthChanged(SheepApiRuntime.currentTurn());
        } catch (Throwable ignored) {
        }
        dispatchMixin(GAME_THREAD, "updateNewMonth", "()V", AndroidMixinTargets.PHASE_RETURN, null);
    }

    public static void onYearChanged() {
        try {
            GameHooks.fire(GameHooks.YEAR_CHANGED);
        } catch (Throwable ignored) {
        }
        try {
            SheepApiRuntime.onYearChanged(SheepApiRuntime.currentTurn());
        } catch (Throwable ignored) {
        }
        dispatchMixin(GAME_THREAD, "updateNewYear", "()V", AndroidMixinTargets.PHASE_RETURN, null);
    }

    public static void onSaveBefore() {
        dispatchMixin(SAVE_GAME, "Save_1", "()V", AndroidMixinTargets.PHASE_HEAD, null);
        try {
            GameHooks.fire(GameHooks.SAVE_BEFORE);
        } catch (Throwable ignored) {
        }
    }

    public static void onSaveAfter() {
        try {
            GameHooks.fire(GameHooks.SAVE_AFTER);
        } catch (Throwable ignored) {
        }
        dispatchMixin(SAVE_GAME, "Save_1", "()V", AndroidMixinTargets.PHASE_RETURN, null);
    }

    private static volatile boolean saveLoadInit = false;

    /** Injected at entry of Menu_LoadSavedGame.loadAction()V. */
    public static void onLoadBefore(Object menu) {
        dispatchMixin(LOAD_SAVED, "loadAction", "()V", AndroidMixinTargets.PHASE_HEAD, menu);
        try {
            int step = readIntField(menu, "iStepID", -1);
            if (step == 0) {
                saveLoadInit = false;
                GameHooks.fire(GameHooks.LOAD_BEFORE);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Injected right before NewGame.initNewGame() inside Menu_LoadSavedGame.loadAction. */
    public static void onSaveLoadInitialize() {
        saveLoadInit = true;
    }

    /** Injected at NewGame.initNewGame() RETURN. */
    public static void onGameInitialized() {
        try {
            boolean fromSave = saveLoadInit;
            saveLoadInit = false;
            String scenario = currentScenarioTag();
            int playerCiv = currentPlayerCivId();
            if (fromSave) {
                GameHooks.fire(GameHooks.LOAD_AFTER);
                GameHooks.fire(GameHooks.SAVE_LOADED, scenario, Integer.valueOf(playerCiv), currentSaveKey());
            } else {
                GameHooks.fire(GameHooks.NEW_GAME_STARTED, scenario, Integer.valueOf(playerCiv));
            }
        } catch (Throwable ignored) {
        }
        dispatchMixin(NEW_GAME, "initNewGame", "()V", AndroidMixinTargets.PHASE_RETURN, null);
    }

    /** Injected at MapScenarios.loadScenario_64() RETURN. */
    public static void onScenarioLoaded() {
        try {
            GameHooks.fire(GameHooks.SCENARIO_LOADED, currentScenarioTag());
        } catch (Throwable ignored) {
        }
        dispatchMixin(MAP_SCENARIOS, "loadScenario_64", "()V", AndroidMixinTargets.PHASE_RETURN, null);
    }

    private static String currentScenarioTag() {
        try {
            ClassLoader cl = MobileHooks.class.getClassLoader();
            Class<?> game = Class.forName("aoc.kingdoms.lukasz.jakowski.Game", false, cl);
            Field msField = game.getDeclaredField("mapScenarios");
            msField.setAccessible(true);
            Object ms = msField.get(null);
            if (ms == null) {
                return "";
            }
            Field tagField = ms.getClass().getDeclaredField("sActiveScenarioTag");
            tagField.setAccessible(true);
            Object tag = tagField.get(ms);
            return tag == null ? "" : String.valueOf(tag);
        } catch (Throwable t) {
            return "";
        }
    }

    private static int currentPlayerCivId() {
        try {
            ClassLoader cl = MobileHooks.class.getClassLoader();
            Class<?> game = Class.forName("aoc.kingdoms.lukasz.jakowski.Game", false, cl);
            Field playerField = game.getDeclaredField("player");
            playerField.setAccessible(true);
            Object player = playerField.get(null);
            if (player == null) {
                return -1;
            }
            Field civField = player.getClass().getDeclaredField("iCivID");
            civField.setAccessible(true);
            return civField.getInt(player);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static String currentSaveKey() {
        try {
            ClassLoader cl = MobileHooks.class.getClassLoader();
            Class<?> mgr = Class.forName("aoc.kingdoms.lukasz.jakowski.SaveLoad.LoadSavedGameManager", false, cl);
            Field keyField = mgr.getDeclaredField("key");
            keyField.setAccessible(true);
            Object key = keyField.get(null);
            if (key != null) {
                return String.valueOf(key);
            }
        } catch (Throwable ignored) {
        }
        try {
            ClassLoader cl = MobileHooks.class.getClassLoader();
            Class<?> mgr = Class.forName("aoc.kingdoms.lukasz.jakowski.SaveLoad.SaveGameManager", false, cl);
            Field keyField = mgr.getDeclaredField("saveKey");
            keyField.setAccessible(true);
            Object key = keyField.get(null);
            if (key != null) {
                return String.valueOf(key);
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static volatile int lastViewId = Integer.MIN_VALUE;

    public static void onMenuViewChanged(Object menuManager) {
        try {
            int viewId = readIntField(menuManager, "viewID", Integer.MIN_VALUE);
            if (viewId == Integer.MIN_VALUE) {
                return;
            }
            int previous;
            synchronized (MobileHooks.class) {
                previous = lastViewId;
                lastViewId = viewId;
            }
            GameHooks.fire(GameHooks.MENU_VIEW_CHANGED, Integer.valueOf(previous), Integer.valueOf(viewId));
        } catch (Throwable ignored) {
        }
    }

    public static void onMenuElementAction(Object menu, int index) {
        dispatchMixin(MENU, "actionElement", "(I)V", AndroidMixinTargets.PHASE_HEAD, menu, Integer.valueOf(index));
        try {
            Object element = null;
            String text = "";
            String type = "";
            if (menu != null) {
                try {
                    Method get = menu.getClass().getMethod("getMenuElement", int.class);
                    get.setAccessible(true);
                    element = get.invoke(menu, index);
                } catch (Throwable ignored) {
                    List<?> elements = readListField(menu, "menuElements");
                    if (elements != null && index >= 0 && index < elements.size()) {
                        element = elements.get(index);
                    }
                }
                if (element != null) {
                    try {
                        Method getText = element.getClass().getMethod("getText");
                        getText.setAccessible(true);
                        Object v = getText.invoke(element);
                        if (v != null) {
                            text = String.valueOf(v);
                        }
                    } catch (Throwable ignored) {
                    }
                    try {
                        Method getType = element.getClass().getMethod("getTypeOfElement");
                        getType.setAccessible(true);
                        Object v = getType.invoke(element);
                        if (v != null) {
                            type = String.valueOf(v);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
            GameHooks.fire(GameHooks.MENU_ELEMENT_CLICK,
                    menu, Integer.valueOf(index), element, text, type);
        } catch (Throwable ignored) {
        }
    }

    public static void onDeclareWarResult(int result, int attackerCivId, int defenderCivId) {
        if (result != 0) {
            GameHooks.fire(GameHooks.WAR_DECLARED, Integer.valueOf(attackerCivId), Integer.valueOf(defenderCivId));
        }
    }

    public static void onPeaceResult(int result, String warKey) {
        if (result != 0) {
            GameHooks.fire(GameHooks.PEACE_MADE, warKey == null ? "" : warKey);
        }
    }

    public static void onDiplomacyAction(String action, int civA, int civB) {
        GameHooks.fire(GameHooks.DIPLOMACY_ACTION, action, Integer.valueOf(civA), Integer.valueOf(civB));
    }

    public static void onDiplomacyAccessResult(int result, int civA, int civB) {
        if (result != 0) {
            GameHooks.fire(GameHooks.DIPLOMACY_ACTION, "military_access.add", Integer.valueOf(civA), Integer.valueOf(civB));
        }
    }

    public static void onBuildingQueuedResult(int result, Object province, int building, int buildingId) {
        if (result != 0) {
            GameHooks.fire(GameHooks.BUILDING_QUEUED, province, Integer.valueOf(building), Integer.valueOf(buildingId));
        }
    }

    public static void onBuildingCompleted(Object province, Object constructed) {
        GameHooks.fire(GameHooks.BUILDING_COMPLETED, province, constructed);
    }

    public static void onRecruitQueuedResult(int result, Object civilization, Object recruit) {
        if (result != 0) {
            GameHooks.fire(GameHooks.RECRUIT_QUEUED, civilization, recruit);
        }
    }

    public static void onArmyMoveOrderedResult(int result, Object civilization, int fromProvinceId, int toProvinceId,
                                               String armyKey, int arg4, int arg5) {
        if (result != 0) {
            GameHooks.fire(GameHooks.ARMY_MOVE_ORDERED, civilization,
                    Integer.valueOf(fromProvinceId), Integer.valueOf(toProvinceId),
                    armyKey == null ? "" : armyKey, Integer.valueOf(arg4), Integer.valueOf(arg5));
        }
    }

    /** Overlay file resolution hook for FileManager.loadFile(String). */
    public static FileHandle resolveFile(String path) {
        dispatchMixin(FILE_MANAGER, "loadFile", LOAD_FILE_DESC, AndroidMixinTargets.PHASE_HEAD, null, path);
        try {
            SheepMobileRuntime rt = SheepMobileRuntime.get();
            return rt == null ? null : rt.resolveFile(path);
        } catch (Throwable t) {
            return null;
        }
    }

    private static int readIntField(Object obj, String name, int fallback) {
        if (obj == null) {
            return fallback;
        }
        try {
            Field f = obj.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.getInt(obj);
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static int readStaticInt(Class<?> cls, String name, int fallback) {
        try {
            Field f = cls.getDeclaredField(name);
            f.setAccessible(true);
            return f.getInt(null);
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static List<?> readListField(Object obj, String name) {
        if (obj == null) {
            return null;
        }
        try {
            Field f = obj.getClass().getDeclaredField(name);
            f.setAccessible(true);
            Object v = f.get(obj);
            return v instanceof List ? (List<?>) v : null;
        } catch (Throwable t) {
            return null;
        }
    }
}
