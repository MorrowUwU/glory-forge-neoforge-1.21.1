#!/usr/bin/env python3
"""EntityStudio（ES）最小验证自动脚本（docs/design/68）。

用法（在项目任意目录执行）：
    python tools/es_verify.py            # 启动开发客户端自动执行 5 步验证并打印总结
    python tools/es_verify.py --tests    # 先跑一遍 Gradle 单测再启动客户端
    python tools/es_verify.py --timeout 900

脚本做的事：
  1. 备份 run/options.txt（客户端退出会写回相机/隐藏 HUD 设置），清理上次验证残留
  2. 复制 run/saves/新的世界（或最新存档）到 run/saves/es_verify_world 作为一次性测试世界
  3. 执行 `gradlew runEsVerify`：客户端 quickPlay 进入测试世界，EsVerifyRunner 在游戏内自动执行 5 步：
       [1] 环境与 ES/Photon/KilaGraph/MineBox3D/LDLib2 版本检查
       [2] /es mount <玩家> body es:player，确认挂载与 ES 树构建并截图
       [3] 内存中生成测试打刀并放主手：探测 ES 模型下 BEWLR 手持渲染与腰间空鞘渲染
       [4] C2S 收刀 → 第一人称主手隐藏 → 攻击自动拔刀，逐项探针断言并截图
       [5] /es unmount 卸载，确认原版手持/腰挂渲染恢复，写出 build/es-verify/report.{md,json}
     附加第 6 组（docs/69）：依次设置左腰/右腰/背后/大偏移+旋转的 stowed，校验 SheathSocket
     与 renderStowed 实际姿态/握点/刀轴一致，并交叉校验挂点几何关系。
  4. 收集截图到 build/es-verify/screenshots/，扫描 run/logs/latest.log 异常
  5. 打印自动总结（PASS/FAIL/SKIP + 截图 + 需人工确认项），并还原 run/options.txt、删除测试世界

退出码：0 全部通过；1 有失败项；2 客户端未产出报告（启动失败/超时）。
"""

from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RUN = ROOT / "run"
SAVES = RUN / "saves"
OUT = ROOT / "build" / "es-verify"
SHOTS_DIR = OUT / "screenshots"
TEST_WORLD = "es_verify_world"
WORLD_MARKER = ".es_verify_marker"
SHOT_PREFIX = "esverify_"
PREFERRED_SOURCE_WORLD = "新的世界"
GENERATED_CONFIG = RUN / "config" / "glory_craft.json"


def log(msg: str) -> None:
    print(msg, flush=True)


def find_source_world() -> Path | None:
    preferred = SAVES / PREFERRED_SOURCE_WORLD
    if preferred.is_dir() and (preferred / "level.dat").is_file():
        return preferred
    candidates = []
    if SAVES.is_dir():
        for entry in SAVES.iterdir():
            if entry.is_dir() and entry.name != TEST_WORLD and (entry / "level.dat").is_file():
                candidates.append(entry)
    candidates.sort(key=lambda p: p.stat().st_mtime, reverse=True)
    return candidates[0] if candidates else None


def remove_tree(path: Path) -> None:
    if path.exists():
        shutil.rmtree(path, ignore_errors=True)


def prepare(options_backup: Path) -> dict:
    OUT.mkdir(parents=True, exist_ok=True)
    if SHOTS_DIR.exists():
        remove_tree(SHOTS_DIR)
    for old in ("report.md", "report.json", "latest.log", "client-run.log"):
        p = OUT / old
        if p.exists():
            p.unlink()

    state = {
        "options_existed": (RUN / "options.txt").is_file(),
        "glory_craft_existed": GENERATED_CONFIG.exists(),
    }
    if state["options_existed"]:
        shutil.copy2(RUN / "options.txt", options_backup)

    # 清理上次脚本创建、但没来得及删除的测试世界（只删带 marker 的）
    target = SAVES / TEST_WORLD
    if target.exists():
        if (target / WORLD_MARKER).is_file():
            remove_tree(target)
        else:
            raise RuntimeError(f"{target} 已存在且不是本脚本创建的（缺少 {WORLD_MARKER}），请先手动确认/改名")

    src = find_source_world()
    if src is None:
        raise RuntimeError("run/saves 下找不到可用存档（需要包含 level.dat 的世界，例如「新的世界」）")
    SAVES.mkdir(parents=True, exist_ok=True)
    log(f"[prepare] 复制测试世界：{src.name} -> {TEST_WORLD}（约 {folder_size_mb(src):.1f} MB）")
    shutil.copytree(src, target)
    (target / WORLD_MARKER).write_text("created by tools/es_verify.py\n", encoding="utf-8")
    state["test_world"] = target

    # 清掉上次验证留下的截图（只删本脚本前缀）
    shots = RUN / "screenshots"
    if shots.is_dir():
        for png in shots.glob(SHOT_PREFIX + "*.png"):
            try:
                png.unlink()
            except OSError:
                pass
    return state


def folder_size_mb(path: Path) -> float:
    total = 0
    for p in path.rglob("*"):
        if p.is_file():
            try:
                total += p.stat().st_size
            except OSError:
                pass
    return total / (1024 * 1024)


def gradle_command(with_tests: bool) -> list[str]:
    if os.name == "nt":
        gradlew = str(ROOT / "gradlew.bat")
    else:
        gradlew = str(ROOT / "gradlew")
    cmd = [gradlew, "--no-build-cache", "--no-configuration-cache"]
    if with_tests:
        cmd.append("test")
    cmd.append("runEsVerify")
    return cmd


def kill_process_tree(proc: subprocess.Popen) -> None:
    if proc.poll() is not None:
        return
    if os.name == "nt":
        try:
            subprocess.run(["taskkill", "/F", "/T", "/PID", str(proc.pid)],
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            return
        except OSError:
            pass
    try:
        proc.kill()
    except OSError:
        pass


def run_client(with_tests: bool, timeout: int) -> tuple[int, bool]:
    log_path = OUT / "client-run.log"
    cmd = gradle_command(with_tests)
    log(f"[run] {' '.join(cmd)}")
    start = time.time()
    timed_out = False
    with open(log_path, "wb") as lf:
        proc = subprocess.Popen(cmd, cwd=str(ROOT), stdout=lf, stderr=subprocess.STDOUT)
        pos = 0
        last_note = 0.0
        while proc.poll() is None:
            time.sleep(2)
            # 增量读取 gradle/客户端日志，实时打印验证探针进度
            try:
                with open(log_path, "r", encoding="utf-8", errors="replace") as rf:
                    rf.seek(pos)
                    chunk = rf.read()
                    pos = rf.tell()
                for line in chunk.splitlines():
                    if "[es-verify]" in line or line.startswith("BUILD") or "\u5931\u8d25" in line:
                        log("  " + line.strip()[:240])
            except OSError:
                pass
            elapsed = time.time() - start
            if elapsed - last_note >= 20:
                last_note = elapsed
                log(f"[run] 客户端验证进行中… 已用 {int(elapsed)} 秒")
            if elapsed > timeout:
                timed_out = True
                log(f"[run] 超过 {timeout} 秒未结束，终止客户端进程")
                kill_process_tree(proc)
                try:
                    proc.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    pass
                break
        rc = proc.returncode if proc.returncode is not None else -1
    log(f"[run] 进程结束：exit={rc}，耗时 {int(time.time() - start)} 秒")
    return rc, timed_out


def collect_outputs() -> dict:
    # 移动截图
    shots_src = RUN / "screenshots"
    SHOTS_DIR.mkdir(parents=True, exist_ok=True)
    moved: list[str] = []
    if shots_src.is_dir():
        for png in sorted(shots_src.glob(SHOT_PREFIX + "*.png")):
            target = SHOTS_DIR / png.name
            try:
                if target.exists():
                    target.unlink()
                shutil.move(str(png), str(target))
                moved.append(target.name)
            except OSError:
                pass

    # 复制最新日志并扫描异常
    latest = RUN / "logs" / "latest.log"
    error_lines: list[str] = []
    es_error_lines: list[str] = []
    if latest.is_file():
        shutil.copy2(latest, OUT / "latest.log")
        try:
            text = latest.read_text(encoding="utf-8", errors="replace")
        except OSError:
            text = ""
        for line in text.splitlines():
            if re.search(r"\b(ERROR|FATAL)\b|Exception|Caused by:", line):
                error_lines.append(line.strip())
                if re.search(r"entitystudio|\[es\]|photon|kilagraph|minebox3d|es-verify|glory_forge", line, re.I):
                    es_error_lines.append(line.strip())
    return {"shots": moved, "error_lines": error_lines, "es_error_lines": es_error_lines}


def print_summary(collected: dict) -> int | None:
    report_md = OUT / "report.md"
    report_json = OUT / "report.json"
    if not report_json.is_file():
        log("\n===== 未找到自动验证报告 build/es-verify/report.json =====")
        run_log = OUT / "client-run.log"
        if run_log.is_file():
            log("client-run.log 末尾：")
            tail = run_log.read_text(encoding="utf-8", errors="replace").splitlines()[-30:]
            for line in tail:
                log("  " + line[:260])
        return None

    report = json.loads(report_json.read_text(encoding="utf-8"))
    if report_md.is_file():
        log("\n" + report_md.read_text(encoding="utf-8"))

    shots = collected["shots"]
    log("## 已收集截图（build/es-verify/screenshots/）")
    if shots:
        for name in shots:
            log(f"- {name}")
    else:
        log("- 无（报告里列出的截图可能未写入磁盘，请检查客户端日志）")

    es_errors = collected["es_error_lines"]
    all_errors = collected["error_lines"]
    log("\n## 日志异常扫描（run/logs/latest.log）")
    log(f"- ERROR/Exception 行总计：{len(all_errors)}（其中与 ES/Photon/本模组相关：{len(es_errors)}）")
    for line in es_errors[:8]:
        log("  - " + line[:240])
    if len(es_errors) > 8:
        log(f"  - …其余 {len(es_errors) - 8} 行见 build/es-verify/latest.log")
    if es_errors:
        log("- 注意：ES 相关日志出现 ERROR/Exception，建议人工查看 build/es-verify/latest.log")

    passed = int(report.get("pass", 0))
    failed = int(report.get("fail", 0))
    skipped = max(0, len(report.get("steps", [])) - passed - failed)
    log("\n## 最终结论")
    log(f"- 自动步骤：PASS {passed} / FAIL {failed} / SKIP {skipped}")
    if failed == 0 and skipped == 0:
        log("- 结论：自动验证（ES 5 步 + Socket 一致性组）全部通过（仍需按报告「需人工确认」目检截图，并另行验证编辑器 Montage 与多人同步）")
        ok = True
    else:
        log("- 结论：存在失败或跳过项，请查看 build/es-verify/report.md 与 client-run.log")
        ok = False
    if es_errors:
        log(f"- 但 ES 相关日志有 {len(es_errors)} 行异常，需人工复核。")
    log(f"- 报告：{report_md}")
    log(f"- JSON：{report_json}")
    log(f"- 客户端日志：{OUT / 'latest.log'}")
    log(f"- 截图目录：{SHOTS_DIR}")
    return 0 if ok else 1


def cleanup(state: dict, options_backup: Path, keep_world: bool = False) -> None:
    # 还原 options.txt（相机模式/hideGui 会被客户端写回）
    try:
        options = RUN / "options.txt"
        if state.get("options_existed") and options_backup.is_file():
            shutil.copy2(options_backup, options)
        elif not state.get("options_existed") and options.is_file():
            options.unlink()
    except OSError as exc:
        log(f"[cleanup] 还原 options.txt 失败：{exc}")

    world = state.get("test_world")
    if not keep_world and world is not None and Path(world).is_dir() and (Path(world) / WORLD_MARKER).is_file():
        remove_tree(Path(world))

    # 上次运行前不存在的默认配置（运行会生成）清理掉
    if not state.get("glory_craft_existed") and GENERATED_CONFIG.is_file():
        try:
            GENERATED_CONFIG.unlink()
        except OSError:
            pass

    # 清理可能残留的本脚本截图
    shots = RUN / "screenshots"
    if shots.is_dir():
        for png in shots.glob(SHOT_PREFIX + "*.png"):
            try:
                png.unlink()
            except OSError:
                pass


def main() -> int:
    parser = argparse.ArgumentParser(description="EntityStudio 最小验证自动脚本")
    parser.add_argument("--tests", action="store_true", help="启动客户端前先跑 Gradle 单测")
    parser.add_argument("--timeout", type=int, default=600, help="客户端验证超时秒数（默认 600）")
    parser.add_argument("--keep-world", action="store_true", help="保留测试世界便于手动复查（默认删除）")
    args = parser.parse_args()

    if not (ROOT / "gradlew.bat").exists() and not (ROOT / "gradlew").exists():
        log(f"找不到 gradlew，脚本位置不对：{ROOT}")
        return 2

    options_backup = OUT / "options.txt.bak"
    state: dict = {}
    exit_code = 2
    try:
        state = prepare(options_backup)
        rc, timed_out = run_client(args.tests, args.timeout)
        collected = collect_outputs()
        summary_code = print_summary(collected)
        if summary_code is None:
            log("- 报告缺失：客户端首次启动依赖下载/编译较慢可适当调大 --timeout；也请检查 client-run.log 是否编译或启动失败。")
            exit_code = 2
        else:
            exit_code = summary_code
            if timed_out:
                log("- 注意：本次运行超时被终止，结果可能不完整。")
        if rc != 0 and summary_code == 0:
            log(f"- 注意：Gradle 进程退出码 {rc}（客户端被 mc.stop() 正常关闭时一般应为 0，可检查日志尾部）。")
    except Exception as exc:  # noqa: BLE001
        log(f"[error] {exc}")
        exit_code = 2
    finally:
        if args.keep_world:
            log(f"[cleanup] --keep-world：保留 {SAVES / TEST_WORLD}（下次运行前需先删除或带 marker 自动清理）")
        cleanup(state, options_backup, keep_world=args.keep_world)
        log("[cleanup] 已还原 options.txt、清理临时文件" + ("" if args.keep_world else "与测试世界"))
    return exit_code


if __name__ == "__main__":
    sys.exit(main())
