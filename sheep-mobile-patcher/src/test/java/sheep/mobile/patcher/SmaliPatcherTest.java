package sheep.mobile.patcher;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SmaliPatcherTest {
    @TempDir
    Path tmp;

    @Test
    void wrapsFileManagerLoadFileAndKeepsMissingRequiredReport() throws Exception {
        Path file = tmp.resolve("aoc/kingdoms/lukasz/jakowski/FileManager.smali");
        Files.createDirectories(file.getParent());
        Files.write(file, (".class public Laoc/kingdoms/lukasz/jakowski/FileManager;\n"
                + ".super Ljava/lang/Object;\n\n"
                + ".method public static loadFile(Ljava/lang/String;)Lcom/badlogic/gdx/files/FileHandle;\n"
                + "    .locals 0\n\n"
                + "    const/4 v0, 0x0\n\n"
                + "    return-object v0\n"
                + ".end method\n").getBytes(StandardCharsets.UTF_8));
        SmaliPatcher.Result r = new SmaliPatcher().patch(tmp);
        boolean filesApplied = false;
        for (MobileHookSpec s : r.applied) {
            if ("core.files".equals(s.id)) {
                filesApplied = true;
            }
        }
        assertTrue(filesApplied, "core.files wrapper should be applied");
        assertTrue(r.missingRequired.toString().contains("core.create"), "missing AA_Game.create should be reported");
        String out = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        assertTrue(out.contains(".method public static sheep$orig$loadFile(Ljava/lang/String;)Lcom/badlogic/gdx/files/FileHandle;"), out);
        assertTrue(out.contains("Lsheep/mobile/MobileHooks;->resolveFile(Ljava/lang/String;)Lcom/badlogic/gdx/files/FileHandle;"), out);
        assertTrue(out.contains(".method public static loadFile(Ljava/lang/String;)Lcom/badlogic/gdx/files/FileHandle;"), out);
    }

    @Test
    void emptyTreeReportsBothRequiredHooksMissing() throws Exception {
        SmaliPatcher.Result r = new SmaliPatcher().patch(tmp);
        assertTrue(r.applied.isEmpty());
        assertEquals(2, r.missingRequired.size(), r.missingRequired.toString());
    }

    @Test
    void paramRegisterMappingHandlesStaticAndInstance() {
        assertEquals(java.util.Arrays.asList("p0", "p1"), SmaliPatcher.paramRegs("(II)V", true));
        assertEquals(java.util.Arrays.asList("p1", "p2"), SmaliPatcher.paramRegs("(II)V", false));
        assertEquals(java.util.Arrays.asList("p0", "p1", "p2"), SmaliPatcher.paramRegs("(ILjava/lang/String;I)V", true));
        assertEquals(java.util.Arrays.asList("p0", "p2", "p3"), SmaliPatcher.paramRegs("(JLjava/lang/String;I)V", true));
        assertEquals("Z", SmaliPatcher.returnType("(II)Z"));
    }
}
