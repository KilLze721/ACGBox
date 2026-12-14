"""预览或清理 ACGBox 三个发布目标的旧上传包和回滚快照。"""

import argparse
import fcntl
import os
import re
import shutil
import stat
import time
from pathlib import Path


RELEASES = Path("/opt/acgbox/releases")
INCOMING = Path("/var/lib/acgbox-deploy/incoming")
LOCKS = Path("/run/lock")
REVISION = re.compile(r"[0-9a-f]{40}")
SNAPSHOT = re.compile(r"([0-9a-f]{40})-([0-9]{14})")


def candidates(component):
    """只识别发布脚本生成的直属目录，当前版本标记异常时停止清理。"""
    releases = RELEASES / component
    incoming = INCOMING / component
    if not releases.exists() and not incoming.exists():
        return
    if releases.resolve() != releases or incoming.resolve() != incoming:
        raise ValueError("目录路径含符号链接")
    current = (releases / "current-revision").read_text().strip()
    if not REVISION.fullmatch(current):
        raise ValueError("当前版本标记无效")

    snapshots = sorted(
        (p for p in releases.iterdir() if SNAPSHOT.fullmatch(p.name)
         and not p.is_symlink() and p.is_dir()),
        key=lambda p: p.name[-14:], reverse=True,
    )
    versions = list(dict.fromkeys(p.name[:40] for p in snapshots))
    if current not in versions:
        raise ValueError("当前版本没有对应快照")

    # 同一提交可能重跑多次，按不同提交保留最近三个版本，另保留首次上线前的备份。
    keep = set(versions[:3]) | {current}
    for snapshot in snapshots[:-1]:
        if snapshot.name[:40] not in keep:
            yield snapshot
    for upload in incoming.iterdir():
        if REVISION.fullmatch(upload.name) and upload.name not in keep:
            yield upload


def old_size(path, cutoff):
    """检查整个版本目录，跳过最近写入、特殊文件、链接及挂载点。"""
    info = path.lstat()
    if max(info.st_mtime, info.st_ctime) >= cutoff:
        return None
    if stat.S_ISREG(info.st_mode):
        return info.st_blocks * 512
    if not stat.S_ISDIR(info.st_mode) or path.is_mount():
        return None
    size = info.st_blocks * 512
    for child in path.iterdir():
        child_size = old_size(child, cutoff)
        if child_size is None:
            return None
        size += child_size
    return size


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="实际清理，默认仅列出候选目录")
    args = parser.parse_args()
    if args.apply and os.geteuid() != 0:
        parser.error("执行清理需要 sudo")
    cutoff = time.time() - 7 * 86400
    total = 0
    failed = False
    for component in ("backend", "frontend", "web"):
        try:
            # 与发布命令共用一把锁，遇到正在发布的组件就跳过。
            flags = os.O_RDONLY | os.O_NOFOLLOW
            # 重启后 /run/lock 可能尚未生成发布锁，管理员预览也需要取得同一把锁。
            if os.geteuid() == 0:
                flags |= os.O_CREAT
            with os.fdopen(os.open(LOCKS / f"acgbox-{component}.lock", flags, 0o644)) as lock:
                fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
                for path in candidates(component):
                    try:
                        size = old_size(path, cutoff)
                    except PermissionError:
                        if args.apply:
                            raise
                        print(f"权限不足，未统计 {path}")
                        continue
                    if size is None:
                        continue
                    if args.apply:
                        shutil.rmtree(path)
                    total += size
                    print(f"{'已清理' if args.apply else '预览'} {size / 2**20:.1f} MiB  {path}")
        except BlockingIOError:
            print(f"{component} 正在发布或清理，跳过")
        except (OSError, ValueError) as error:
            failed = True
            print(f"{component} 已停止处理：{error}")
    print(f"合计 {total / 2**20:.1f} MiB")
    return int(failed)


if __name__ == "__main__":
    raise SystemExit(main())
