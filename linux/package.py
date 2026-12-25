"""Build the architecture-independent Debian package with Python's standard library."""
from pathlib import Path
import gzip, io, tarfile, sys, ast, re
from urllib.parse import urlsplit,parse_qs
root=Path(__file__).resolve().parent
src=(root/"bbm-tube").read_bytes().replace(b"\r\n",b"\n")
tree=ast.parse(src)
compile(tree,"bbm-tube","exec")
helpers=ast.Module([item for item in tree.body if isinstance(item,ast.FunctionDef)],type_ignores=[])
exec(compile(helpers,"helpers","exec"))
assert canonical("https://youtu.be/xhXtQn98h9E?t=40")=="https://www.youtube.com/watch?v=xhXtQn98h9E"
assert canonical("https://youtube.com/live/xhXtQn98h9E")==canonical("https://youtu.be/xhXtQn98h9E")
for link in ["https://@youtu.be/xhXtQn98h9E","file:///etc/passwd","https://youtube.com.example.net/watch?v=xhXtQn98h9E","https://you:pass@youtu.be/xhXtQn98h9E","--exec","http://127.0.0.1"]:
    assert not canonical(link)
assert metrics("BBM|512|1024|NA|2048|60")== (50.0,"512.0 B / 1.0 KiB    2.0 KiB/s    1:00 left")
assert metrics("BBM|123|NA|NA|NA|NA")[0]==0
assert metrics("noise") is None
def pack(entries):
    buffer=io.BytesIO()
    with tarfile.open(fileobj=buffer,mode="w",format=tarfile.GNU_FORMAT) as t:
        directories = {d for path, _, _ in entries for d in Path(path).parents if d != Path(".")}
        for directory in sorted(directories, key=lambda d: (len(d.parts), d.as_posix())):
            info = tarfile.TarInfo("./" + directory.as_posix())
            info.type = tarfile.DIRTYPE
            info.mode = 0o755
            info.uname = info.gname = "root"
            t.addfile(info)
        for path,data,mode in entries:
            info=tarfile.TarInfo("./"+path)
            info.mode=mode
            info.uname=info.gname="root"
            info.size=len(data)
            t.addfile(info,io.BytesIO(data))
    return gzip.compress(buffer.getvalue(),mtime=0)
control=b"""Package: bbm-tube
Version: 1.0.5-2
Architecture: all
Section: video
Priority: optional
Maintainer: Aakash Sharma <xskysharma@users.noreply.github.com>
Depends: python3 (>= 3.9), python3-tk, mpv, yt-dlp, ffmpeg
Recommends: xwayland
Homepage: https://github.com/xskysharma/bbm-tube
Description: BBM-Tube desktop player for X11 and XWayland
 Play local media and YouTube links and save permitted videos.
"""
desktop=b"""[Desktop Entry]
Type=Application
Name=BBM-Tube
Comment=Play media and manage downloads
Exec=/usr/bin/bbm-tube
Icon=bbm-tube
Terminal=false
Categories=AudioVideo;Player;
"""
files=[("usr/bin/bbm-tube",src,0o755),("usr/share/applications/bbm-tube.desktop",desktop,0o644),("usr/share/pixmaps/bbm-tube.png",(root/"icon.png").read_bytes(),0o644),("usr/share/doc/bbm-tube/copyright",(root.parent/"LICENSE").read_bytes(),0o644)]
out=Path(sys.argv[1] if len(sys.argv)>1 else "bbm-tube_1.0.5-2_all.deb")
with out.open("wb") as ar:
    ar.write(b"!<arch>\n")
    for name,data in [("debian-binary",b"2.0\n"),("control.tar.gz",pack([("control",control,0o644)])),("data.tar.gz",pack(files))]:
        header=f"{name:<16}{0:<12}{0:<6}{0:<6}{100644:<8}{len(data):<10}\x60\n".encode()
        assert len(header)==60
        ar.write(header+data+(b"\n" if len(data)%2 else b""))
with out.open("rb") as ar:
    assert ar.read(8)==b"!<arch>\n"
    for expected in ["debian-binary","control.tar.gz","data.tar.gz"]:
        h=ar.read(60)
        assert h[:16].strip().decode()==expected
        n=int(h[48:58])
        raw=ar.read(n)
        ar.read(n%2)
        if expected.startswith("data"):
            with tarfile.open(fileobj=io.BytesIO(raw)) as t:
                for path,data,mode in files:
                    for parent in Path(path).parents:
                        if parent != Path("."):
                            directory = t.getmember("./" + parent.as_posix())
                            assert directory.isdir() and directory.offset < t.getmember("./"+path).offset
                    assert t.extractfile("./"+path).read()==data and t.getmember("./"+path).mode==mode
print("Passed link, progress, syntax and archive checks",out,out.stat().st_size)
