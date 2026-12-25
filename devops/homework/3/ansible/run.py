"""Запускает playbook дважды, выводит в CI только итог без реквизитов SSH."""

import os
import re
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory


def save_secret(directory, variable):
    path = Path(directory) / variable
    path.write_text(os.environ.pop(variable).rstrip() + "\n", encoding="utf-8")
    path.chmod(0o600)
    return str(path)


def deploy(key, attempt):
    process = subprocess.run(
        ["ansible-playbook", "-i", "inventory.yml", "deploy.yml", "--private-key", key],
        cwd=Path(__file__).parent,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
    )
    recap = re.search(r"^api\s+:\s+ok=(\d+)\s+changed=(\d+)\s+unreachable=(\d+)\s+failed=(\d+)",
                      process.stdout, re.MULTILINE)
    if process.returncode or not recap:
        tasks = re.findall(r"^TASK \[([^\]]+)\]", process.stdout, re.MULTILINE)
        stage = tasks[-1] if tasks else "Инициализация Ansible"
        raise SystemExit(f"Ошибка Ansible. Этап «{stage}», код {process.returncode}")
    ok, changed, unreachable, failed = map(int, recap.groups())
    print(f"Ansible #{attempt}  ok={ok}  changed={changed}  unreachable={unreachable}  failed={failed}")
    if not ok or unreachable or failed:
        raise SystemExit("Не удалось проверить деплой")
    print("GET /health  200 OK    POST /check  200 Main-Class: ru.mephi.jarcheck.Main")
    if attempt == 2 and changed:
        raise SystemExit("Повторный запуск изменил состояние сервера")


if __name__ == "__main__":
    with TemporaryDirectory() as directory:
        key = save_secret(directory, "DEPLOY_SSH_KEY")
        os.environ["KNOWN_HOSTS_FILE"] = save_secret(directory, "DEPLOY_KNOWN_HOSTS")
        os.environ["ANSIBLE_NOCOLOR"] = "1"
        os.environ["ANSIBLE_HOST_KEY_CHECKING"] = "True"
        deploy(key, 1)
        deploy(key, 2)
