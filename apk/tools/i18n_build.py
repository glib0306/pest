"""Builds app/src/main/assets/i18n/zh.tsv from translation files (key<TAB>chinese), using the kinds in
tools/i18n_strings.tsv (run i18n_extract.py first).

  python tools/i18n_build.py tools/i18n/zh_*.tsv
Keys whose translation equals the key (identifiers, SQL, paths) are left out. Reports source strings still
missing a translation.
"""
import glob, io, os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(os.path.dirname(HERE), "app", "src", "main", "assets", "i18n", "zh.tsv")


def main(paths):
    kinds = {}
    for l in io.open(os.path.join(HERE, "i18n_strings.tsv"), encoding="utf-8"):
        p = l.rstrip("\n").split("\t")
        kinds[p[0]] = p[1]
    zh = {}
    for pattern in paths:
        for path in glob.glob(pattern):
            for no, l in enumerate(io.open(path, encoding="utf-8-sig"), 1):
                l = l.rstrip("\r\n")
                if not l or l.startswith("#"):
                    continue
                k, _, v = l.partition("\t")
                v = v.split("\t")[0]
                if not k.strip() or not _:
                    # a multi-line text typed with real line breaks instead of \n: its pieces would become
                    # wrong keys (an empty key turns every blank line into that Chinese text)
                    sys.exit("%s:%d: no English key or no TAB; write line breaks as \\n" % (path, no))
                if v.strip():
                    zh[k] = v
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    n = 0
    with io.open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write("# GPI interface texts: English<TAB>Simplified Chinese<TAB>kind (full | frag). Built by apk/tools/i18n_build.py.\n")
        for k in sorted(zh):
            if k == zh[k]:
                continue
            f.write("%s\t%s\t%s\n" % (k, zh[k], kinds.get(k, "full")))
            n += 1
    missing = [k for k in kinds if k not in zh]
    print("%d translations -> %s; %d source strings without translation" % (n, OUT, len(missing)))
    for k in missing[:30]:
        print("  missing:", k)


if __name__ == "__main__":
    main(sys.argv[1:])
