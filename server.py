"""Flask bridge between the HTML page and the C backend (./timetable).

The C program keeps its data in memory, so (like the Java version) every request
replays the list of earlier successful commands, runs the new one, then sends
6 (Exit). The browser keeps that list ("log"), so the server stays stateless and
every visitor gets their own separate data.
"""
import os
import re
import subprocess
from flask import Flask, request, jsonify

app = Flask(__name__, static_folder="static", static_url_path="/static")

HERE = os.path.dirname(os.path.abspath(__file__))
EXE = os.path.join(HERE, "timetable.exe" if os.name == "nt" else "timetable")
DAYS, PERIODS = 5, 6
PROMPT = "Enter your choice: "
MENU_START = "\n1. Add Subject"
WORD = re.compile(r"^\S{1,19}$")  # same rule as the Java form (also blocks newline injection)


class BackendError(Exception):
    pass


def execute(log, action):
    stdin = "".join(log) + action + "6\n"
    try:
        proc = subprocess.run([EXE], input=stdin, capture_output=True,
                              text=True, timeout=5)
    except FileNotFoundError:
        raise BackendError("Backend not found. Compile it: gcc backend.c -o timetable")
    except subprocess.TimeoutExpired:
        raise BackendError("Backend timed out.")
    out = (proc.stdout or "").replace("\r\n", "\n")
    parts = out.split(PROMPT)
    n = len(log) + 1
    if len(parts) <= n:
        raise BackendError("Unexpected output from the backend.")
    seg = parts[n]
    cut = seg.find(MENU_START)
    return seg[:cut] if cut >= 0 else seg


def message(seg):
    s = seg.strip()
    i = s.rfind(": ")
    return s[i + 2:].strip() if i >= 0 else s


def clean_log(raw):
    if not isinstance(raw, list) or len(raw) > 500 or not all(isinstance(c, str) for c in raw):
        raise BackendError("Bad request.")
    return raw


def list_subjects(log):
    rows = []
    for line in execute(log, "2\n").split("\n"):
        t = line.strip()
        if not t or t.startswith("Section") or t.startswith("No subjects"):
            continue
        parts = t.split()
        if len(parts) == 5:
            rows.append(parts)
    return rows


def key(sec, name):  # the C program prints only 10 characters of a name
    return sec + "|" + name[:10]


def cell(line, p):
    s = 6 + 12 * p
    if len(line) <= s:
        return ""
    c = line[s:s + 12].strip()
    return "" if c == "-----" else c


def api(fn):
    def wrapper():
        try:
            body = request.get_json(force=True, silent=True) or {}
            return jsonify(fn(body, clean_log(body.get("log", []))))
        except BackendError as e:
            return jsonify({"error": str(e)}), 200
    wrapper.__name__ = fn.__name__
    return wrapper


@app.route("/api/add", methods=["POST"])
@api
def add(b, log):
    sec, name, teacher = b.get("section"), str(b.get("name", "")), str(b.get("teacher", ""))
    per = b.get("perWeek")
    if sec not in (1, 2) or not WORD.match(name) or not WORD.match(teacher) \
            or not isinstance(per, int) or not 1 <= per <= DAYS:
        return {"ok": False, "message": "Subject and teacher: 1 to 19 characters, no spaces."}
    cmd = f"1\n{sec}\n{name}\n{teacher}\n{2 if b.get('lab') else 1}\n{per}\n"
    msg = message(execute(log, cmd))
    ok = msg == "Subject added."
    return {"ok": ok, "message": msg, "cmd": cmd if ok else None}


@app.route("/api/subjects", methods=["POST"])
@api
def subjects(b, log):
    return {"rows": list_subjects(log)}


@app.route("/api/delete", methods=["POST"])
@api
def delete(b, log):
    sec, name = b.get("section"), str(b.get("name", ""))
    if sec not in (1, 2) or not WORD.match(name):
        return {"ok": False, "message": "Invalid subject."}
    cmd = f"3\n{sec}\n{name}\n"
    msg = message(execute(log, cmd))
    ok = msg == "Subject deleted."
    return {"ok": ok, "message": msg, "cmd": cmd if ok else None}


@app.route("/api/generate", methods=["POST"])
@api
def generate(b, log):
    seg = execute(log, "4\n")
    if "Timetable generated." in seg:
        warnings = [l.strip() for l in seg.split("\n") if l.startswith("Warning:")]
        return {"ok": True, "message": "Timetable generated.", "warnings": warnings, "cmd": "4\n"}
    return {"ok": False, "message": seg.strip(), "warnings": []}


@app.route("/api/timetable", methods=["POST"])
@api
def timetable(b, log):
    sec = b.get("section")
    if sec not in (1, 2):
        return {"error": "Bad section."}
    letter = "A" if sec == 1 else "B"
    labs = {key(r[0], r[1]) for r in list_subjects(log) if r[3] == "Lab"}
    lines = execute(log, f"5\n{sec}\n").split("\n")
    i = 0
    while i < len(lines) and "TIMETABLE - SECTION" not in lines[i]:
        i += 1
    i += 2
    grid = []
    for d in range(DAYS):
        subj = lines[i] if i < len(lines) else ""
        teach = lines[i + 1] if i + 1 < len(lines) else ""
        row = []
        for p in range(PERIODS):
            s = cell(subj, p)
            row.append({"subject": s, "teacher": cell(teach, p),
                        "lab": bool(s) and key(letter, s) in labs})
        grid.append(row)
        i += 3
    return {"grid": grid}


@app.route("/")
def home():
    return app.send_static_file("index.html")


if __name__ == "__main__":
    app.run(host="0.0.0.0", port=int(os.environ.get("PORT", 5001)), debug=os.environ.get("PORT") is None)
