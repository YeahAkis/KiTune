import json
import threading

import yt_dlp

_idle = []
_lock = threading.Lock()

def _create(quickjs_bin: str):
    return yt_dlp.YoutubeDL({
        'format': 'bestaudio[ext=webm]/bestaudio[ext=m4a]/bestaudio',
        'js_runtimes': {'quickjs': {'path': quickjs_bin}},
        'quiet': True,
        'no_warnings': True,
        'skip_download': True,
        'noplaylist': True,
        'no_color': True,
        'ignoreerrors': False,
        'noprogress': True,
        'geo_bypass': True,
        'socket_timeout': 10,
        'extractor_args': {
            'youtube': {
                'skip': ['hls', 'dash', 'translated_subs'],
            }
        },
    })

def _acquire(quickjs_bin: str):
    with _lock:
        if _idle:
            return _idle.pop()
    return _create(quickjs_bin)

def _release(ydl):
    with _lock:
        _idle.append(ydl)

def _user_agent(f):
    return (f.get('http_headers') or {}).get('User-Agent')

def prewarm(quickjs_bin: str):
    _release(_acquire(quickjs_bin))

def download(quickjs_bin: str, video_id: str) -> str:
    ydl = _acquire(quickjs_bin)
    try:
        info = ydl.extract_info(video_id, download=False)
    finally:
        _release(ydl)
    best = None
    best_abr = -1
    for f in (info.get('formats') or []):
        if f.get('vcodec', 'none') != 'none':
            continue
        abr = f.get('abr') or 0
        if abr > best_abr:
            best_abr = abr
            best = f
    if best is None:
        best = info
    result = {
        'id': info.get('id'),
        'format_id': best.get('format_id'),
        'url': best.get('url'),
        'user_agent': _user_agent(best),
        'filesize': best.get('filesize') or best.get('filesize_approx') or 0,
        'formats': [
            {
                'format_id': f.get('format_id'),
                'url': f.get('url'),
                'user_agent': _user_agent(f),
                'abr': f.get('abr'),
                'filesize': f.get('filesize') or f.get('filesize_approx'),
            }
            for f in (info.get('formats') or [])
            if f.get('vcodec', 'none') == 'none' and f.get('url')
        ]
    }
    return json.dumps(result)

def upgrade(package_name):
    try:
        import ensurepip

        ensurepip.bootstrap()
    except Exception as e:
        print(f"Error running ensurepip: {e}")

    from pip._internal import main as pip_main

    status = pip_main(['install', '--upgrade', package_name])
    if status != 0:
        raise RuntimeError(f"pip exited with status {status}")
