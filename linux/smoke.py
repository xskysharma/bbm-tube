import runpy
import tkinter as tk
import time
import tempfile
import subprocess
from pathlib import Path
app = runpy.run_path('/usr/bin/bbm-tube')['Desktop'](tk.Tk())
try:
    app.root.update()
    app.play("http://127.0.0.1/test.mp4")
    assert app.player is None
    app.play("/etc/passwd")
    assert app.player is None
    for geometry in ('440x360', '1000x700'):
        app.root.geometry(geometry)
        app.root.update()
        assert app.video.winfo_width() > 200
        assert app.video.winfo_height() > 70
    app.fullscreen()
    app.root.update()
    app.fullscreen()
    app.float_mode()
    app.float_mode()
    with tempfile.TemporaryDirectory() as tmp:
        clip = Path(tmp) / 'silent.mp4'
        subprocess.run(['ffmpeg','-loglevel','error','-f','lavfi','-i','color=c=blue:s=320x180:d=8','-an','-c:v','mpeg4',str(clip)],check=True)
        app.play(str(clip))
        for _ in range(50):
            app.root.update()
            if app.send('get_property', 'time-pos'):
                break
            time.sleep(.1)
        else:
            raise AssertionError("mpv IPC did not start")
        assert app.player.poll() is None
finally:
    app.close()
