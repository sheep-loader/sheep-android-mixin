package sheep.loader.mixin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Fixed method targets that the Android mobile runtime can dispatch to from
 * its injected DEX wrappers. This is the first ("event") backend of the
 * sheep-android-mixin pipeline: a translated Mixin handler is only accepted
 * when its target method appears here and the requested phase is available.
 *
 * <p>Only Phase-1 support is listed: method-entry HEAD and normal-return
 * RETURN/TAIL callbacks. Mid-method injectors (@Redirect/@ModifyArg/@At
 * INVOKE etc.) and arbitrary methods require the native ART hook runtime or
 * offline DEX weaving and are intentionally absent from this table.</p>
 */
public final class AndroidMixinTargets {
    public static final String PHASE_HEAD = "HEAD";
    public static final String PHASE_RETURN = "RETURN";
    public static final String PHASE_TAIL = "TAIL";

    public static final class Target {
        public final String owner;
        public final String name;
        public final String desc;
        public final boolean head;
        public final boolean ret;

        Target(String owner, String name, String desc, boolean head, boolean ret) {
            this.owner = owner;
            this.name = name;
            this.desc = desc;
            this.head = head;
            this.ret = ret;
        }

        public boolean supportsPhase(String phase) {
            String p = normalizePhase(phase);
            if (PHASE_HEAD.equals(p)) {
                return head;
            }
            if (PHASE_RETURN.equals(p) || PHASE_TAIL.equals(p)) {
                return ret;
            }
            return false;
        }

        public String display() {
            return owner.replace('/', '.') + "." + name + desc;
        }
    }

    private static final List<Target> ALL = Collections.unmodifiableList(build());

    private static final String AA_GAME = "aoc/kingdoms/lukasz/jakowski/AA_Game";
    private static final String FILE_MANAGER = "aoc/kingdoms/lukasz/jakowski/FileManager";
    private static final String CALENDAR = "aoc/kingdoms/lukasz/jakowski/Game_Calendar";
    private static final String GAME_THREAD = "aoc/kingdoms/lukasz/jakowski/GameThreads/GameThread";
    private static final String SAVE_GAME = "aoc/kingdoms/lukasz/jakowski/SaveLoad/SaveGameManager";
    private static final String LOAD_SAVED = "aoc/kingdoms/lukasz/menus/LoadSave/Menu_LoadSavedGame";
    private static final String MENU = "aoc/kingdoms/lukasz/menu/Menu";
    private static final String MAP_SCENARIOS = "aoc/kingdoms/lukasz/map/map/MapScenarios";
    private static final String NEW_GAME = "aoc/kingdoms/lukasz/menus/NewGame/NewGame";

    private static List<Target> build() {
        List<Target> list = new ArrayList<Target>();
        // Lifecycle / frame / shutdown
        list.add(new Target(AA_GAME, "create", "()V", true, true));
        list.add(new Target(AA_GAME, "render", "()V", false, true));
        list.add(new Target(AA_GAME, "dispose", "()V", true, false));
        // Overlay file lookup (HEAD only; return override is not supported by event backend)
        list.add(new Target(FILE_MANAGER, "loadFile",
                "(Ljava/lang/String;)Lcom/badlogic/gdx/files/FileHandle;", true, false));
        // Calendar / turns
        list.add(new Target(CALENDAR, "updateDateNextTurn", "()V", false, true));
        list.add(new Target(CALENDAR, "nextDays", "(I)V", true, true));
        list.add(new Target(GAME_THREAD, "updateNewMonth", "()V", false, true));
        list.add(new Target(GAME_THREAD, "updateNewYear", "()V", false, true));
        // Save / load / scenario
        list.add(new Target(SAVE_GAME, "Save_1", "()V", true, true));
        list.add(new Target(LOAD_SAVED, "loadAction", "()V", true, false));
        list.add(new Target(MAP_SCENARIOS, "loadScenario_64", "()V", false, true));
        list.add(new Target(NEW_GAME, "initNewGame", "()V", false, true));
        // Menu action (HEAD with index argument)
        list.add(new Target(MENU, "actionElement", "(I)V", true, false));
        return list;
    }

    private AndroidMixinTargets() {
    }

    public static List<Target> all() {
        return ALL;
    }

    public static Target find(String owner, String name, String desc) {
        String normalized = normalizeOwner(owner);
        String d = desc == null ? "" : desc.trim();
        for (Target target : ALL) {
            if (target.owner.equals(normalized) && target.name.equals(name) && target.desc.equals(d)) {
                return target;
            }
        }
        return null;
    }

    public static String normalizeOwner(String owner) {
        if (owner == null) {
            return "";
        }
        String s = owner.trim();
        if (s.startsWith("L") && s.endsWith(";") && s.length() > 2) {
            s = s.substring(1, s.length() - 1);
        }
        return s.replace('.', '/');
    }

    public static String normalizePhase(String phase) {
        return phase == null ? "" : phase.trim().toUpperCase(Locale.ROOT);
    }

    public static boolean isValidPhase(String phase) {
        String p = normalizePhase(phase);
        return PHASE_HEAD.equals(p) || PHASE_RETURN.equals(p) || PHASE_TAIL.equals(p);
    }

    public static String key(String owner, String name, String desc) {
        return normalizeOwner(owner) + "#" + name + desc;
    }
}
