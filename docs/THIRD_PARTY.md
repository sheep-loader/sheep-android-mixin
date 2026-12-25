# Third-party notices

The Sheep loader distribution contains no game files, no game assets and no JRE.

## Project license / 项目许可证

The original code of sheep-loader, sheep-api, sheep-installer and the bundled examples is **dual-licensed**:

1. **GPL-3.0-or-later** (GNU General Public License version 3 or any later version) — see the repository root `LICENSE` file;
2. **Sheep Authorized Closed-Source License** — see `LICENSE-CLOSED-SOURCE.md`. Closed-source use/modification/distribution is allowed **only with prior written authorization** from the copyright holder, requires attribution, and does not automatically extend to downstream recipients. Downstream recipients that want to use or redistribute closed-source must obtain separate written authorization from the copyright holder; otherwise they must comply with GPL-3.0-or-later (open-source obligations).

Without such written authorization, users may only use the project under GPL-3.0-or-later. The third-party components below remain under their own licenses and are not relicensed by the project's dual license.

The following third-party components are bundled under `payload/lib/` (installed to `sheep-mod/.sheep/lib/`) and loaded at runtime by the loader agent:

## SpongePowered Mixin 0.15.5 (Fabric fork, Mixin 0.8.7)

Bytecode Mixin runtime used for `@Mixin` / `@Inject` / `@Redirect` etc. File: `sponge-mixin-0.15.5.jar`.
Licensed under the MIT License — https://github.com/FabricMC/Mixin (see `LICENSE.txt` inside the jar).

## ASM 9.6

Files: `asm-9.6.jar`, `asm-tree-9.6.jar`, `asm-commons-9.6.jar`, `asm-util-9.6.jar`, `asm-analysis-9.6.jar`.
Used by the loader transformer and the Mixin runtime.

```text
ASM: a very small and fast Java bytecode manipulation framework
Copyright (c) 2000-2011 INRIA, France Telecom
All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions
are met:
1. Redistributions of source code must retain the above copyright
  notice, this list of conditions and the following disclaimer.
2. Redistributions in binary form must reproduce the above copyright
  notice, this list of conditions and the following disclaimer in the
  documentation and/or other materials provided with the distribution.
3. Neither the name of the copyright holders nor the names of its
  contributors may be used to endorse or promote products derived from
  this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF
THE POSSIBILITY OF SUCH DAMAGE.
```

## libGDX (compile-time only)

`sheep-loader`, `sheep-api` and examples compile against the public libGDX 1.12.1 API (`Files`, `FileHandle`, Scene2D/Scene2D.UI; Apache License 2.0).
libGDX classes are **not** bundled; at runtime they are provided by the user's own Age of History 3 installation.

## 手机修改工具（sheep-mobile-patcher.jar，仅工具，不分发游戏文件）

`sheep-mobile-patcher.jar` 聚合了以下第三方开源库，用于在桌面本地改写 APK 与转换 mod；各库仍受其自身许可证约束：

- **dexlib2 / baksmali / smali 2.5.2**（`org.smali`）：反汇编/汇编 DEX，BSD 风格许可证（Copyright Jesus Freke 等，详见上游 LICENSE）。
- **axml 2.1.3**（`de.upb.cs.swt:axml`，pxb.android axml）：读取/写入二进制 AndroidManifest.xml，Apache License 2.0。
- **apksig 8.13.2**（`com.android.tools.build:apksig`）：APK v1+v2 签名，Apache License 2.0。
- **R8 / D8 8.13.25**（`com.android.tools:r8`）：把代码 mod 的 JVM class 转为 DEX，BSD 3-Clause 许可证。
- **SLF4J 1.7.36**（api + nop）：日志门面，MIT License。
- **org.smali:util / guava 等传递依赖**：遵循各自许可证。

手机运行时 DEX（`sheep/mobile/runtime.dex`）只包含本项目代码（以及编译后的 `sheep-api`/`sheep-core` 子集），不包含 libGDX 或任何游戏类；libGDX 与游戏类由用户手机上的游戏本体提供。
