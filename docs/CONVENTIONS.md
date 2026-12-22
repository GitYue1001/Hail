# Hail 工作约定（唯一来源）

本文件是 `Hail` 项目的工作约定唯一来源；如与对话中的临时口径冲突，以本文件为准。
Fork 关系：`GitYue1001/Hail` ← `aistra0528/Hail`。

## 1. 四步闭环

1. 用户提需求 → 先给完整方案 +「最终呈现效果」，**不得直接改代码**。
2. 用户确认后才动代码。
3. 改完构建、装机验收，**不主动 commit / push**。
4. 用户验收通过并明确说「提交 / 推送」后，才 commit + push。

禁止跳步，禁止「改完顺手 push」。一需求一提交，提交信息只说明该需求，不夹带无关改动。

## 2. 分支与远程

- `origin` = `git@github.com:GitYue1001/Hail.git`（自己的 fork）
- `upstream` = `git@github.com:aistra0528/Hail.git`（只读同步源）
- `main` 保持与 `upstream/main` 一致，只做同步，不直接开发：
  `git fetch upstream && git checkout main && git merge --ff-only upstream/main`
- 每个新功能从最新 `main` 切 `feat/功能名` 分支；验收通过后再合并/推送。
- 上游 `main` 有 Weblate 自动翻译提交；同步前先 fetch，feature 分支用 rebase 跟随，避免分叉。
- 本机无全局 git，使用 WorkBuddy 自带 PortableGit：
  `D:\Program Files\WorkBuddy\versions\5.13.2\resources\vendor\PortableGit\cmd\git.exe`
- 推送首选 SSH：`git -c core.sshCommand="ssh -o BatchMode=yes" push ...`，推后 `git ls-remote` 核对。

## 3. 构建与验收交付

- **交付两个包，可同机共存**：
  - release APK：`com.aistra.hail`，走混淆/资源压缩，最接近真实发布；
  - debug 测试 APK：`com.aistra.hail.debug`（`applicationIdSuffix = ".debug"`），与 release 不冲突，便于快速联调、查数据。
- 构建入口：`./gradlew assembleRelease assembleDebug`；产物在 `app/build/outputs/apk/{release,debug}/Hail-v<versionName>.apk`。
- 构建环境：`JAVA_HOME=C:/Users/Yue/.gradle/jdks/jdk-21`（项目要求 Java 21 toolchain，本机 Android Studio jbr 为 Java 25、PATH 默认 Java 8），`ANDROID_HOME=C:/Users/Yue/AppData/Local/Android/Sdk`；须把 PortableGit 的 `cmd` 目录加入 PATH（`build.gradle.kts` 用 `providers.exec` 调 `git`）。
- wrapper 指定的 Gradle 9.4.1 在 `services.gradle.org` 下载超时；用本机已缓存的 `C:/Users/Yue/.gradle/wrapper/dists/gradle-9.8.2-bin/3wb4k92zt3y241x5qwqkhg6w0/gradle-9.8.2/bin/gradle.bat` 构建（AGP 9.2.1 / Kotlin 2.3.21，compileSdk 36 / minSdk 23 / targetSdk 36）。
- 无 `signing.properties` 时 release 复用 debug 签名，release 可覆盖安装；不要提交任何签名密钥文件。
- 装机验收：`adb install -r <apk>`；Hail 的冻结能力依赖 Shizuku / Root / Device Owner，模拟器验收须先具备相应权限环境。
- 截图必须 `screencap -p /sdcard/x.png` + `adb pull`；adb 前 `export MSYS_NO_PATHCONV=1`。
- **模拟器止损**：难以定位的反复点击操作，同一操作失败 2 次即停下求助，不硬耗。

## 4. 版本与发版

- **沿用上游版本源**：`app/build.gradle.kts` 中的 `versionCode = 35`、`versionName = "1.11.0"` 平时不动；release 默认带 `-g<commitHash>` 后缀（commit subject 以 `[release]` 开头时不带）。
- 需要发 fork 自己的版本时，由用户明确指定版本号后再 bump，并同步 CHANGELOG 与 README。
- 发版流程：先写 `CHANGELOG.md` 的 `## <ver>` 段 + README 版本号 → annotated tag 推 origin；Release 正文直接写本次更新内容，不能只放 changelog 对比链接。

## 5. 测试与数据安全

- 纯函数 / 状态逻辑改动必须补单元测试并跑通；未改动的部分不强求补测。
- 若需在模拟器写入或修改应用数据，先备份（debug 包 `run-as` tar 备份），验收后按备份还原；**严禁清数据**。

## 6. 代码与协作风格

- **ponytail 模式**：最少的新代码完整解决问题；每次回复末尾用 1–2 行说明跳过了什么 / 有什么风险。
- **UI 通用**：多行内容的字段（如多选一项一行），栏目名称/标签默认垂直居中于内容块，不顶对齐。
- **文档同批同步**：README / 设计说明 / CHANGELOG / 工作日志 / MEMORY 与代码改动同批处理。
- 上游翻译文件（Weblate 相关 `values-*/strings.xml`）不手动改，避免与上游冲突。

---
确认日期：2026-12-22
