"""Generate the Altium Designer projects for the GPI boards from boards.py.

Output (per board, in pcb/<Board>/):
  GPI_<Board>.PrjPcb   - Altium PCB project (INI text)
  GPI_<Board>.SchDoc   - schematic, Altium *ASCII* SchDoc (net-label style: every pin gets a stub wire + net label)
  GPI_<Board>.NET      - Protel netlist (fallback: netlist-driven PCB if the SchDoc does not open)
  GPI_<Board>_BOM.csv  - bill of materials
  GPI_<Board>_Pins.md  - pin/net table for review and wiring
and pcb/GPI_Sensor_Network.DsnWrk (workspace that opens both projects).

Run:  python pcb/tools/gen_altium.py        (Python 3.7+, no packages needed)
"""
import csv, hashlib, os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import boards as B

PCB = os.path.dirname(HERE)
GRID = 10            # Altium ASCII units are 10 mil: 10 = 100 mil
PIN_LEN = 20         # 200 mil
STUB = 20            # wire stub from the pin end to the net label
BODY_W = 100


def uid(*parts):
    h = hashlib.md5("|".join(map(str, parts)).encode()).hexdigest().upper()
    return "".join(chr(65 + int(h[i:i + 2], 16) % 26) for i in range(0, 16, 2))


def esc(s):
    return str(s).replace("|", "/")


def pin_name(n):
    return "R\\E\\" if n == "~RE" else n   # Altium overbar syntax


class Sheet:
    def __init__(self, title, w, h):
        self.recs = []
        self.add(RECORD=31, FONTIDCOUNT=2, SIZE1=10, FONTNAME1="Arial", SIZE2=14, FONTNAME2="Arial", BOLD2="T",
                 USEMBCS="T", ISBOC="T", HOTSPOTGRIDON="T", HOTSPOTGRIDSIZE=4, SHEETSTYLE=0, SYSTEMFONT=1,
                 BORDERON="T", TITLEBLOCKON="F", SHEETNUMBERSPACESIZE=4, AREACOLOR=16317695, SNAPGRIDON="T",
                 SNAPGRIDSIZE=10, VISIBLEGRIDON="T", VISIBLEGRIDSIZE=10, CUSTOMX=w, CUSTOMY=h, USECUSTOMSHEET="T",
                 CUSTOMXZONES=6, CUSTOMYZONES=4, CUSTOMMARGINWIDTH=20, DISPLAY_UNIT=4)
        self.text(title, 40, h - 50, font=2)

    def add(self, **kv):
        self.recs.append(kv)
        return len(self.recs) - 1          # index used as OWNERINDEX (sheet record = 0)

    def text(self, s, x, y, font=1, owner=None):
        kv = dict(RECORD=4, LOCATION_X=x, LOCATION_Y=y, COLOR=8388608, FONTID=font, TEXT=esc(s))
        if owner is not None: kv.update(OWNERINDEX=owner, OWNERPARTID=-1)
        return self.add(**kv)

    def wire(self, x1, y1, x2, y2):
        self.add(RECORD=27, LINEWIDTH=1, COLOR=8388608, LOCATIONCOUNT=2, X1=x1, Y1=y1, X2=x2, Y2=y2, INDEXINSHEET=-1)

    def netlabel(self, name, x, y, right):
        self.add(RECORD=25, LOCATION_X=x, LOCATION_Y=y + 1, COLOR=128, FONTID=1, TEXT=esc(name),
                 JUSTIFICATION=0 if right else 2)

    def component(self, ref, comp, x, y):
        """x, y = top-left of the body. Pins split left/right; returns the bounding height."""
        pins = sorted(comp["pins"].items())
        n = len(pins)
        left = pins[: (n + 1) // 2] if n > 2 else pins[:1]
        right = pins[len(left):]
        rows = max(len(left), len(right))
        h = (rows + 1) * GRID
        ci = self.add(RECORD=1, LIBREFERENCE=esc(comp["value"]), COMPONENTDESCRIPTION=esc(comp["desc"]),
                      PARTCOUNT=2, DISPLAYMODECOUNT=1, INDEXINSHEET=-1, OWNERPARTID=-1, LOCATION_X=x, LOCATION_Y=y,
                      CURRENTPARTID=1, LIBRARYPATH="*", SOURCELIBRARYNAME="GPI_Library.SchLib", SHEETPARTFILENAME="*",
                      TARGETFILENAME="*", UNIQUEID=uid(ref, comp["value"]), AREACOLOR=11599871, COLOR=128,
                      PARTIDLOCKED="F", DESIGNITEMID=esc(comp["value"]), ALLPINCOUNT=n)
        self.add(RECORD=14, OWNERINDEX=ci, OWNERPARTID=1, LOCATION_X=x, LOCATION_Y=y - h, CORNER_X=x + BODY_W,
                 CORNER_Y=y, LINEWIDTH=1, COLOR=128, AREACOLOR=11599871, ISSOLID="T")
        for side, lst in (("L", left), ("R", right)):
            for i, (no, (name, net)) in enumerate(lst):
                py = y - (i + 1) * GRID
                if side == "L":
                    bx, cong, hx = x, 2, x - PIN_LEN          # orientation 2 = hot end to the left
                else:
                    bx, cong, hx = x + BODY_W, 0, x + BODY_W + PIN_LEN
                self.add(RECORD=2, OWNERINDEX=ci, OWNERPARTID=1, ELECTRICAL=4, PINCONGLOMERATE=cong | 0x08 | 0x10,
                         PINLENGTH=PIN_LEN, LOCATION_X=bx, LOCATION_Y=py, NAME=esc(pin_name(name)), DESIGNATOR=no,
                         FORMALTYPE=1, SWAPIDPIN=no, UNIQUEID=uid(ref, no))
                if net:
                    ex = hx - STUB if side == "L" else hx + STUB
                    self.wire(hx, py, ex, py)
                    self.netlabel(net, ex if side == "R" else ex, py, side == "R")
        self.add(RECORD=34, OWNERINDEX=ci, OWNERPARTID=-1, LOCATION_X=x, LOCATION_Y=y + 3, COLOR=8388608, FONTID=1,
                 TEXT=ref, NAME="Designator", READONLYSTATE=1, INDEXINSHEET=-1, UNIQUEID=uid(ref, "des"))
        self.add(RECORD=41, OWNERINDEX=ci, OWNERPARTID=-1, LOCATION_X=x, LOCATION_Y=y - h - 9, COLOR=8388608, FONTID=1,
                 TEXT=esc(comp["value"]), NAME="Comment", INDEXINSHEET=-1, UNIQUEID=uid(ref, "cmt"))
        if comp.get("mpn"):
            self.add(RECORD=41, OWNERINDEX=ci, OWNERPARTID=-1, LOCATION_X=x, LOCATION_Y=y - h - 18, COLOR=8388608,
                     FONTID=1, TEXT=esc(comp["mpn"]), NAME="Manufacturer Part Number", ISHIDDEN="T", INDEXINSHEET=-1)
        il = self.add(RECORD=44, OWNERINDEX=ci)
        self.add(RECORD=45, OWNERINDEX=il, DESCRIPTION=esc(comp["desc"])[:60], USECOMPONENTLIBRARY="T",
                 MODELNAME=comp["footprint"], MODELTYPE="PCBLIB", DATAFILECOUNT=1, MODELDATAFILEENTITY0=comp["footprint"],
                 MODELDATAFILEKIND0="PCBLib", ISCURRENT="T", INDEXINSHEET=-1, UNIQUEID=uid(ref, "fp"))
        return h

    def dump(self):
        out = ["|HEADER=Protel for Windows - Schematic Capture Ascii File Version 5.0|WEIGHT=%d" % len(self.recs)]
        for kv in self.recs:
            out.append("|" + "|".join("%s=%s" % (k.replace("_X", ".X").replace("_Y", ".Y"), v) for k, v in kv.items()))
        return "\r\n".join(out) + "\r\n"


def schematic(name, board, title):
    refs = sorted(board, key=lambda r: (0 if r == "U1" else 1, r.rstrip("0123456789"), int("".join(ch for ch in r if ch.isdigit()) or 0)))
    col_w, cols = 260, 5
    heights = {r: (max((len(board[r]["pins"]) + 1) // 2, 1) + 1) * GRID for r in refs}
    sh_w = col_w * cols + 80
    # pack columns top-down
    colx, coly, place = 0, 0, {}
    col_h = 1500
    for r in refs:
        hgt = heights[r] + 40
        if coly + hgt > col_h and coly > 0:
            colx += 1; coly = 0
        place[r] = (80 + colx * col_w, coly)
        coly += hgt
    sh_w = 80 + (colx + 1) * col_w
    sh_h = col_h + 120
    s = Sheet(title + "  (generated from pcb/tools/boards.py)", sh_w, sh_h)
    for r in refs:
        x, dy = place[r]
        s.component(r, board[r], x + 30, sh_h - 80 - dy)
    s.text("Connectivity is by net labels. Source of truth: pcb/tools/boards.py; regenerate after any change.", 40, 30)
    return s.dump()


def protel_netlist(board):
    out = []
    for ref, c in sorted(board.items()):
        out += ["[", ref, c["footprint"], c["value"], "", "", "", "]"]
    for net, pins in sorted(B.nets_of(board).items()):
        out += ["(", net] + ["%s-%s" % (r, n) for r, n, _ in sorted(pins)] + [")"]
    return "\r\n".join(out) + "\r\n"


def bom(board, path):
    groups = {}
    for ref, c in board.items():
        k = (c["value"], c["footprint"], c["desc"], c.get("mpn", ""))
        groups.setdefault(k, []).append(ref)
    with open(path, "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["Line", "Designators", "Qty", "Value", "Footprint", "Description", "MPN"])
        for i, (k, refs) in enumerate(sorted(groups.items(), key=lambda kv: sorted(kv[1])[0]), 1):
            w.writerow([i, " ".join(sorted(refs)), len(refs), k[0], k[1], k[2], k[3]])


def pins_md(name, board, path):
    L = ["# GPI %s: pins and nets (generated)\n" % name, "| Net | Pins |", "|---|---|"]
    for net, pins in sorted(B.nets_of(board).items()):
        L.append("| %s | %s |" % (net, ", ".join("%s.%s (%s)" % (r, n, nm) for r, n, nm in sorted(pins))))
    L += ["", "| Ref | Value | Footprint | Description |", "|---|---|---|---|"]
    for ref, c in sorted(board.items()):
        L.append("| %s | %s | %s | %s |" % (ref, c["value"], c["footprint"], c["desc"]))
    open(path, "w", encoding="utf-8").write("\n".join(L) + "\n")


def prjpcb(name):
    return f"""[Design]
Version=1.0
HierarchyMode=0
ChannelRoomNamingStyle=0
ReleasesFolder=
OutputPath=Project Outputs for GPI_{name}
LogFolderPath=
ManagedProjectGUID=
IncludeDesignatorsInRepository=0

[Document1]
DocumentPath=GPI_{name}.SchDoc
AnnotationEnabled=1
DoLibraryUpdate=1
DoDatabaseUpdate=1
ClassGenCCAutoEnabled=1
ClassGenCCAutoRoomEnabled=1
ClassGenNCAutoScope=None
DItemRevisionGUID=
GenerateClassCluster=0

[Document2]
DocumentPath=GPI_{name}_BOM.csv

[Document3]
DocumentPath=GPI_{name}_Pins.md

[Parameter1]
Name=ProjectTitle
Value=GPI {name}

[Parameter2]
Name=Revision
Value=A (generated, not yet reviewed in Altium)
"""


def main():
    problems = []
    for name, meta in B.BOARDS.items():
        board = meta["build"]()
        problems += ["%s: %s" % (name, p) for p in B.check(board)]
        d = os.path.join(PCB, name)
        os.makedirs(d, exist_ok=True)
        open(os.path.join(d, f"GPI_{name}.SchDoc"), "w", encoding="ascii", newline="").write(
            schematic(name, board, meta["title"]))
        open(os.path.join(d, f"GPI_{name}.NET"), "w", encoding="ascii", newline="").write(protel_netlist(board))
        open(os.path.join(d, f"GPI_{name}.PrjPcb"), "w", encoding="ascii", newline="\r\n").write(prjpcb(name))
        bom(board, os.path.join(d, f"GPI_{name}_BOM.csv"))
        pins_md(name, board, os.path.join(d, f"GPI_{name}_Pins.md"))
        nets = B.nets_of(board)
        print("%-8s %2d parts  %2d nets  %3d pin connections" % (name, len(board), len(nets), sum(map(len, nets.values()))))
    ws = "[Design Workspace]\r\nVersion=1.0\r\n\r\n[Project1]\r\nProjectPath=Gateway\\GPI_Gateway.PrjPcb\r\n\r\n[Project2]\r\nProjectPath=Node\\GPI_Node.PrjPcb\r\n"
    open(os.path.join(PCB, "GPI_Sensor_Network.DsnWrk"), "w", encoding="ascii", newline="").write(ws)
    if problems:
        print("CHECK FAILED:\n  " + "\n  ".join(problems)); sys.exit(1)
    print("connectivity check OK (every net has >= 2 pins)")


if __name__ == "__main__":
    main()
