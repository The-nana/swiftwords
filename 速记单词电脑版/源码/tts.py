# -*- coding: utf-8 -*-
"""Windows 系统语音朗读（SAPI / System.Speech），免第三方依赖。"""
import subprocess
import threading
import xml.sax.saxutils as saxutils

CREATE_NO_WINDOW = 0x08000000

# 与安卓端一致的拼写预防规范化
ACRONYM_MAP = {
    'AIDS': 'aids', 'BC': 'B C', 'AD': 'A D', 'PC': 'P C', 'X-ray': 'ex ray',
}


def normalize_text(text):
    s = str(text or '').strip()
    if s in ACRONYM_MAP:
        return ACRONYM_MAP[s]
    import re
    s = re.sub(r'\bsb\.?\b', 'somebody', s, flags=re.I)
    s = re.sub(r'\bsth\.?\b', 'something', s, flags=re.I)
    s = s.replace('(', ' ').replace(')', ' ').replace(' - ', '-')
    s = re.sub(r'\s+', ' ', s).strip()
    out = []
    for tok in s.split(' '):
        if re.fullmatch(r'[A-Z]{2,}', tok):
            out.append(' '.join(tok))
        elif re.fullmatch(r'[A-Za-z]+', tok) and tok != 'I':
            out.append(tok.lower())
        else:
            out.append(tok)
    return ' '.join(out)


class WindowsTTS:
    def __init__(self):
        self._proc = None
        self._lock = threading.Lock()
        self._available = None

    def available(self):
        if self._available is not None:
            return self._available
        try:
            p = subprocess.run(
                ['powershell', '-NoProfile', '-Command',
                 'Add-Type -AssemblyName System.Speech; '
                 '(New-Object System.Speech.Synthesis.SpeechSynthesizer).GetInstalledVoices().Count'],
                capture_output=True, text=True, timeout=8, creationflags=CREATE_NO_WINDOW)
            self._available = p.returncode == 0 and p.stdout.strip().isdigit() and int(p.stdout.strip()) > 0
        except Exception:
            self._available = False
        return self._available

    def stop(self):
        with self._lock:
            if self._proc is not None:
                try:
                    self._proc.terminate()
                except Exception:
                    pass
                self._proc = None

    def speak(self, text, rate=0.9, pitch=1.0):
        """rate: 0.5~2.0 倍速；pitch: 0.5~2.0 音调倍率。"""
        value = normalize_text(text)
        if not value:
            return False
        try:
            rate_pct = max(50, min(200, int(round(rate * 100))))
            pitch_pct = max(50, min(200, int(round((pitch - 1.0) * 100))))
            rate_attr = 'default' if rate_pct == 100 else f'{rate_pct}%'
            pitch_attr = 'default' if pitch_pct == 0 else f'+{pitch_pct}%'
            if pitch_pct < 0:
                pitch_attr = f'{pitch_pct}%'
            ssml = ("<speak version='1.0' xmlns='http://www.w3.org/2001/10/Synthesis' xml:lang='en-US'>"
                    f"<prosody rate='{rate_attr}' pitch='{pitch_attr}'>{saxutils.escape(value)}</prosody>"
                    "</speak>")
            ps = (
                "Add-Type -AssemblyName System.Speech; "
                "$s=New-Object System.Speech.Synthesis.SpeechSynthesizer; "
                "$s.SelectVoiceByHints([System.Speech.Synthesis.VoiceGender]::Female,"
                "[System.Speech.Synthesis.VoiceAge]::Adult,0,[System.Globalization.CultureInfo]::GetCultureInfo('en-US')); "
                "$s.SpeakSsml($args[0]); $s.Dispose()"
            )
            with self._lock:
                if self._proc is not None:
                    try:
                        self._proc.terminate()
                    except Exception:
                        pass
                self._proc = subprocess.Popen(
                    ['powershell', '-NoProfile', '-Command', ps, ssml],
                    stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                    creationflags=CREATE_NO_WINDOW)
            return True
        except Exception:
            return False
