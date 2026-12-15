"""Extracts user-visible English string literals from the app's Java sources for translation.

Output: apk/tools/i18n_strings.tsv   key<TAB>kind<TAB>file
  kind = full  (a complete UI text)  or  frag (a piece joined with "+" to values at run time)
Keys are the run-time strings with \\n and \\t written as escapes. Existing translations in
app/src/main/assets/i18n/zh.tsv are kept; scripts/i18n_check.py lists what is missing.
"""
import os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(os.path.dirname(HERE), "app", "src", "main", "java", "com", "gpi", "app")
OUT = os.path.join(HERE, "i18n_strings.tsv")

LIT = re.compile(r'"((?:[^"\\\n]|\\.)*)"')
CODE = re.compile(r"^(SELECT|INSERT|UPDATE|DELETE|CREATE|ALTER|DROP|PRAGMA|WITH)\b|\bFROM\b|=\?|\bWHERE\b|^[a-z0-9_.:/\-]*$|^[A-Z0-9_]+$"
                  r"|^%[-0-9.]*[sdf]$|\.(json|csv|pdf|jpg|png|tflite|txt|geojson|bmp)$|^(com|android|androidx|java)\.|^https?:|^#[0-9A-Fa-f]{6}")
SKIP_CALL = re.compile(r"(?:^|[^A-Za-z0-9_])(getString|optString|getInt|optInt|getJSONArray|optJSONArray|put|s|l|i|d|has|num|str|row|rows|exec|query|"
                       r"getColumnIndex|equals|equalsIgnoreCase|startsWith|endsWith|contains|Log\.\w|audit|setAction|getStringExtra|putExtra|"
                       r"getBooleanExtra|getLongExtra|getIntExtra|Prefs\.\w+|prefs\.\w+|split|replace|matches|format|tag)\(\s*$")


def unescape(s):
    return re.sub(r"\\(u[0-9a-fA-F]{4}|.)", lambda m: chr(int(m.group(1)[1:], 16)) if m.group(1)[0] == "u" and len(m.group(1)) == 5
                  else {"n": "\n", "t": "\t", '"': '"', "\\": "\\", "'": "'"}.get(m.group(1), m.group(1)), s)


def main():
    keys = {}
    for root, _, files in os.walk(SRC):
        for fn in files:
            if not fn.endswith(".java"):
                continue
            text = open(os.path.join(root, fn), encoding="utf-8").read()
            text = re.sub(r"/\*.*?\*/", lambda m: " " * len(m.group(0)), text, flags=re.S)
            for line in text.splitlines():
                if line.strip().startswith("//"):
                    continue
                for m in LIT.finditer(line):
                    raw = m.group(1)
                    s = unescape(raw)
                    before, after = line[:m.start()], line[m.end():]
                    joined = before.rstrip().endswith(("+", "?", ":")) or after.lstrip().startswith(("+", ":"))
                    piece = joined and s != s.strip()            # " saved." in "License " + id + " saved."
                    if not re.search(r"[A-Za-z]{2,}", s) or (CODE.search(s.strip()) and not (piece and re.fullmatch(r"[a-z]+[.!?]?", s.strip()))):
                        continue
                    if SKIP_CALL.search(before):
                        continue
                    if not re.search(r"[A-Z][a-z]|[a-z] [a-z]|[a-z][.:!?…]", s):   # identifiers, codes
                        continue
                    frag = joined
                    kind = "frag" if frag else "full"
                    k = s.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")
                    if k not in keys or (keys[k][0] == "frag" and kind == "full"):
                        keys[k] = (kind, fn)
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        for k in sorted(keys, key=lambda k: (keys[k][1], k)):
            f.write("%s\t%s\t%s\n" % (k, keys[k][0], keys[k][1]))
    full = sum(1 for v in keys.values() if v[0] == "full")
    print("%d strings (%d full, %d fragments) -> %s" % (len(keys), full, len(keys) - full, OUT))


if __name__ == "__main__":
    sys.exit(main())
