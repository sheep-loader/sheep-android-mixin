package sheep.mobile.patcher;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** One DEX wrapper target and the MobileHooks template used to wrap it. */
final class MobileHookSpec {
    enum Kind {
        CREATE, FILE_OVERLAY, ENTRY_NOARG, AFTER_NOARG, AFTER_THIS, ENTRY_THIS_INT,
        ENTRY_THIS_ARG0, TURN, SAVE, LOAD_ACTION, WAR_RESULT, PEACE_RESULT,
        DIPLOMACY_VOID, ACCESS_RESULT, BUILDING_QUEUED, RECRUIT_QUEUED, ARMY_MOVE,
        LAUNCHER_CREATED
    }

    final String id;
    final String owner;      // internal name, e.g. aoc/.../AA_Game
    final String method;
    final String desc;
    final Kind kind;
    final String handler;    // MobileHooks method (may be empty for composite kinds)
    final String action;     // diplomacy action constant, or "before"/"after" handler names
    final boolean required;

    MobileHookSpec(String id, String owner, String method, String desc, Kind kind,
                   String handler, String action, boolean required) {
        this.id = id;
        this.owner = owner;
        this.method = method;
        this.desc = desc;
        this.kind = kind;
        this.handler = handler == null ? "" : handler;
        this.action = action == null ? "" : action;
        this.required = required;
    }

    String signature() {
        return method + desc;
    }

    String key() {
        return owner + "->" + method + desc;
    }

    private static final String AA_GAME = "aoc/kingdoms/lukasz/jakowski/AA_Game";
    private static final String FILE_MANAGER = "aoc/kingdoms/lukasz/jakowski/FileManager";
    private static final String CAL = "aoc/kingdoms/lukasz/jakowski/Game_Calendar";
    private static final String THREAD = "aoc/kingdoms/lukasz/jakowski/GameThreads/GameThread";
    private static final String SAVE = "aoc/kingdoms/lukasz/jakowski/SaveLoad/SaveGameManager";
    private static final String LOAD = "aoc/kingdoms/lukasz/menus/LoadSave/Menu_LoadSavedGame";
    private static final String MENU_MANAGER = "aoc/kingdoms/lukasz/menu/MenuManager";
    private static final String MENU = "aoc/kingdoms/lukasz/menu/Menu";
    private static final String DIPLOMACY = "aoc/kingdoms/lukasz/map/diplomacy/DiplomacyManager";
    private static final String PROVINCE = "aoc/kingdoms/lukasz/map/province/Province";
    private static final String CIV = "aoc/kingdoms/lukasz/map/civilization/Civilization";
    private static final String MAP_SCENARIOS = "aoc/kingdoms/lukasz/map/map/MapScenarios";
    private static final String NEW_GAME = "aoc/kingdoms/lukasz/menus/NewGame/NewGame";
    private static final String LAUNCHER = "aoc/kingdoms/lukasz/jakowski/AndroidLauncher";
    private static final String VIEW_DESC = "(Laoc/kingdoms/lukasz/menu/View;)V";

    static final List<MobileHookSpec> ALL = Collections.unmodifiableList(buildAll());

    private static List<MobileHookSpec> buildAll() {
        List<MobileHookSpec> l = new ArrayList<MobileHookSpec>();
        // Core lifecycle (required: game create + overlay file routing)
        l.add(new MobileHookSpec("core.create", AA_GAME, "create", "()V", Kind.CREATE, "", "", true));
        l.add(new MobileHookSpec("core.files", FILE_MANAGER, "loadFile",
                "(Ljava/lang/String;)Lcom/badlogic/gdx/files/FileHandle;", Kind.FILE_OVERLAY, "resolveFile", "", true));
        l.add(new MobileHookSpec("core.android_launcher", LAUNCHER, "onCreate",
                "(Landroid/os/Bundle;)V", Kind.LAUNCHER_CREATED, "onLauncherCreated", "", false));
        l.add(new MobileHookSpec("event.frame", AA_GAME, "render", "()V", Kind.AFTER_NOARG, "onFrame", "", false));
        l.add(new MobileHookSpec("event.shutdown", AA_GAME, "dispose", "()V", Kind.ENTRY_NOARG, "onDispose", "", false));
        l.add(new MobileHookSpec("event.date", CAL, "updateDateNextTurn", "()V", Kind.AFTER_NOARG, "onDateChanged", "", false));
        l.add(new MobileHookSpec("event.month", THREAD, "updateNewMonth", "()V", Kind.AFTER_NOARG, "onMonthChanged", "", false));
        l.add(new MobileHookSpec("event.year", THREAD, "updateNewYear", "()V", Kind.AFTER_NOARG, "onYearChanged", "", false));
        l.add(new MobileHookSpec("event.turn", CAL, "nextDays", "(I)V", Kind.TURN, "", "onTurnBefore,onTurnAfter", false));
        l.add(new MobileHookSpec("event.save", SAVE, "Save_1", "()V", Kind.SAVE, "", "onSaveBefore,onSaveAfter", false));
        l.add(new MobileHookSpec("event.load", LOAD, "loadAction", "()V", Kind.LOAD_ACTION, "onLoadBefore", "", false));
        l.add(new MobileHookSpec("event.scenario", MAP_SCENARIOS, "loadScenario_64", "()V", Kind.AFTER_NOARG, "onScenarioLoaded", "", false));
        l.add(new MobileHookSpec("event.newgame", NEW_GAME, "initNewGame", "()V", Kind.AFTER_NOARG, "onGameInitialized", "", false));
        l.add(new MobileHookSpec("event.menu.view1", MENU_MANAGER, "setViewID", VIEW_DESC, Kind.AFTER_THIS, "onMenuViewChanged", "", false));
        l.add(new MobileHookSpec("event.menu.view2", MENU_MANAGER, "setViewIDWithoutAnimation", VIEW_DESC, Kind.AFTER_THIS, "onMenuViewChanged", "", false));
        l.add(new MobileHookSpec("event.menu.click", MENU, "actionElement", "(I)V", Kind.ENTRY_THIS_INT, "onMenuElementAction", "", false));
        l.add(new MobileHookSpec("event.war", DIPLOMACY, "declareWar", "(IIZLjava/util/List;Z)Z", Kind.WAR_RESULT, "onDeclareWarResult", "", false));
        l.add(new MobileHookSpec("event.peace", DIPLOMACY, "whitePeace", "(Ljava/lang/String;)Z", Kind.PEACE_RESULT, "onPeaceResult", "", false));
        String[][] dip = {
                {"addAlliance", "alliance.add"},
                {"removeAlliance", "alliance.remove"},
                {"addTruce", "truce.add"},
                {"removeTruce", "truce.remove"},
                {"addNonAggressionPact", "non_aggression.add"},
                {"removeNonAggressionPact", "non_aggression.remove"},
                {"removeMilitaryAccess", "military_access.remove"},
                {"addGuarantee", "guarantee.add"},
                {"removeGuarantee", "guarantee.remove"},
                {"addVassal", "vassal.add"},
        };
        for (String[] d : dip) {
            l.add(new MobileHookSpec("event.diplomacy." + d[0], DIPLOMACY, d[0], "(II)V", Kind.DIPLOMACY_VOID, "onDiplomacyAction", d[1], false));
        }
        l.add(new MobileHookSpec("event.diplomacy.addMilitaryAccess", DIPLOMACY, "addMilitaryAccess", "(II)Z", Kind.ACCESS_RESULT, "onDiplomacyAccessResult", "", false));
        l.add(new MobileHookSpec("event.building.queue", PROVINCE, "addBuildingConstruction", "(II)Z", Kind.BUILDING_QUEUED, "onBuildingQueuedResult", "", false));
        l.add(new MobileHookSpec("event.building.complete", PROVINCE, "addNewBuilding",
                "(Laoc/kingdoms/lukasz/map/province/ProvinceConstructedBuilding;)V", Kind.ENTRY_THIS_ARG0, "onBuildingCompleted", "", false));
        l.add(new MobileHookSpec("event.recruit", CIV, "recruitArmy",
                "(Laoc/kingdoms/lukasz/map/army/ArmyRecruit;)Z", Kind.RECRUIT_QUEUED, "onRecruitQueuedResult", "", false));
        l.add(new MobileHookSpec("event.army", CIV, "newMove", "(IILjava/lang/String;IZ)Z", Kind.ARMY_MOVE, "onArmyMoveOrderedResult", "", false));
        return l;
    }

    static List<String> handlerNames() {
        // kept for diagnostics
        return Arrays.asList("onGameCreate", "resolveFile", "onLauncherCreated", "onFrame");
    }
}
