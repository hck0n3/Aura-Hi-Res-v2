"""The autoheal kill switch (row 1202): the repository variable AUTOHEAL_ENABLED, read before anything else runs.

Unset or anything else = on. false / off / 0 / no / falso, in any case and with spaces around = OFF. Standard library only, so the
workflow's first job can run it from a sparse checkout of this one file.
"""
import os
import sys

OFF = {"false", "off", "0", "no", "falso"}


def enabled(value):
    return (value or "").strip().lower() not in OFF


def main():
    on = enabled(os.environ.get("AUTOHEAL_ENABLED"))
    line = f"enabled={'true' if on else 'false'}\n"
    path = os.environ.get("GITHUB_OUTPUT")
    if path:
        with open(path, "a", encoding="utf-8") as f:
            f.write(line)
    print(line, end="" if on else "Autoheal is switched off (AUTOHEAL_ENABLED)\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
