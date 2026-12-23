# -*- coding: utf-8 -*-
"""速记单词 电脑版（便携版）— 原生桌面应用，数据全部保存在本文件夹内。"""
import json
import os
import random
import re
import sys
import time
import tkinter as tk
from tkinter import ttk, messagebox, filedialog, simpledialog

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from tts import WindowsTTS
from exporter import export_wrongbook

VERSION = '2.6.4'
APP_TITLE = f'速记单词 v{VERSION} · 电脑版'

if getattr(sys, 'frozen', False):
    BASE = os.path.dirname(sys.executable)
else:
    BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    if not os.path.exists(os.path.join(BASE, '词库', 'words.json')):
        BASE = os.path.join(BASE, '便携版')

DATA = os.path.join(BASE, '数据')
VOCAB = os.path.join(BASE, '词库')
os.makedirs(DATA, exist_ok=True)


def load_json(name, default):
    p = os.path.join(DATA, name)
    try:
        if os.path.exists(p):
            with open(p, encoding='utf-8') as f:
                return json.load(f)
    except Exception:
        pass
    return default


def save_json(name, obj):
    try:
        with open(os.path.join(DATA, name), 'w', encoding='utf-8') as f:
            json.dump(obj, f, ensure_ascii=False)
    except Exception:
        pass


def cn_norm(s):
    return re.sub(r'[\s，。、；：！？（）()\[\]【】·\-—…"\'.,;:!?/]', '', str(s or ''))


def en_norm(s):
    return re.sub(r'[^a-z]', '', str(s or '').lower())


def meaning_parts(w):
    out = []
    raw = str(w.get('meaningRaw') or '')
    for part in re.split(r'[；;，,、]', raw):
        part = part.strip()
        if part:
            out.append(part)
    for m in (w.get('meanings') or []):
        if m and m not in out:
            out.append(m)
    return out or [raw]


def load_groups():
    try:
        with open(os.path.join(VOCAB, '同义组.json'), encoding='utf-8') as f:
            groups = json.load(f)
    except Exception:
        groups = []
    of = {}
    for i, g in enumerate(groups):
        for x in g:
            of.setdefault(cn_norm(x), i)
    return groups, of


CN_GROUPS, CN_GROUP_OF = load_groups()


def match_chinese(inp, w):
    a = cn_norm(inp)
    if not a:
        return False
    for part in meaning_parts(w):
        b = cn_norm(part)
        if not b:
            continue
        if a == b or (len(a) >= 2 and len(b) >= 2 and (a in b or b in a)):
            return True
        ga, gb = CN_GROUP_OF.get(a), CN_GROUP_OF.get(b)
        if ga is not None and ga == gb:
            return True
    return False


def match_english(inp, w):
    a = en_norm(inp)
    if not a:
        return False
    cands = [w.get('word', '')] + list(w.get('synonyms') or [])
    return any(a == en_norm(c) for c in cands if c)


THEMES = {
    '柔和': dict(bg='#f4f2ff', card='#ffffff', text='#2b2b3a', sub='#7b7b92',
                 accent='#8a7cf0', line='#e3e0f3', base='#d87296', ok='#2e9e5b', bad='#d9534f'),
    '鲜艳': dict(bg='#fef0f7', card='#ffffff', text='#2b2b3a', sub='#7b7b92',
                 accent='#e0559a', line='#f3d3e6', base='#2aa698', ok='#2e9e5b', bad='#d9534f'),
    '简约': dict(bg='#f5f5f5', card='#ffffff', text='#2b2b3a', sub='#666666',
                 accent='#555555', line='#dddddd', base='#5e5e5e', ok='#2e9e5b', bad='#d9534f'),
}

DEFAULT_SETTINGS = {
    'theme': '柔和', 'fontScale': 100, 'rate': 90, 'pitch': 100,
    'autoSpeak': False, 'idleEnabled': True, 'idleDelay': 10, 'idleStep': 3,
    'idlePercent': 5, 'idleMax': 6, 'quizCount': 30, 'quizMinutes': 5,
    'libOpt': [True, True, True, True, True],
}


class App(tk.Tk):
    def __init__(self):
        super().__init__()
        self.title(APP_TITLE)
        self.geometry('860x680')
        self.minsize(700, 560)
        self.settings = dict(DEFAULT_SETTINGS)
        self.settings.update(load_json('设置.json', {}))
        self.progress = load_json('进度.json', {})
        self.history = load_json('历史.json', [])
        self.stats = load_json('统计.json', {})
        self.custom = load_json('自定义词.json', [])
        self.deleted = load_json('删除词.json', [])
        self.tts = WindowsTTS()
        self._load_words()
        self._apply_theme()
        self._build_ui()
        self.show_home()
        self.after(300, self._restore_session)
        self.after(1000, self._tick)

    # ---------- 词库与进度 ----------
    def _load_words(self):
        try:
            with open(os.path.join(VOCAB, 'words.json'), encoding='utf-8') as f:
                data = json.load(f)
            src = data.get('words', [])
        except Exception as e:
            messagebox.showerror('词库错误', f'无法读取词库：{e}')
            src = []
        self.words = []
        for w in src:
            if w.get('id') in self.deleted:
                continue
            item = dict(w)
            p = self.progress.get(w['id'], {})
            item['weight'] = p.get('w', w.get('weight', 0.5))
            item['cooldown'] = p.get('c', 0)
            item['wrongInputs'] = p.get('wr', [])
            self.words.append(item)
        self.words.extend(self.custom)
        self.byid = {w['id']: w for w in self.words}
        self.byword = {w['word']: w for w in self.words}
        self.hidden = set(load_json('隐藏词.json', []))
        self.base_words = [w for w in self.words if w.get('isBase') and w['id'] not in self.hidden]
        self.variant_words = [w for w in self.words if not w.get('isBase') and w['id'] not in self.hidden]

    def persist_word(self, w):
        self.progress[w['id']] = {'w': w['weight'], 'c': w['cooldown'], 'wr': w['wrongInputs']}
        save_json('进度.json', self.progress)

    def persist_all(self):
        save_json('进度.json', self.progress)
        save_json('历史.json', self.history)
        save_json('统计.json', self.stats)
        save_json('设置.json', self.settings)
        save_json('隐藏词.json', sorted(self.hidden))

    def variants_of(self, w):
        """与手机端一致：变形词 + 高置信度同族相关词。"""
        seen = {w['id']}
        out = []
        kids = [x for x in self.variant_words if x.get('baseId') == w['id']]
        rel = [self.byword.get(n) for n in (w.get('related') or [])]
        rel = [x for x in rel if x]
        for group in (kids, rel, [k for r in rel for k in self.variant_words if k.get('baseId') == r['id']]):
            for x in group:
                if x['id'] not in seen and x['id'] not in self.hidden and len(out) < 20:
                    seen.add(x['id'])
                    out.append(x)
        return out

    def meaning_display(self, w):
        return '\n'.join(meaning_parts(w)[:3])

    def example_display(self, w):
        ex = w.get('example') or ''
        if not ex:
            return ''
        tr = w.get('exampleTranslation') or ''
        return f'例句：{ex}' + (f'\n{tr}' if tr else '')

    # ---------- 主题 ----------
    def _apply_theme(self):
        c = THEMES.get(self.settings.get('theme', '柔和'), THEMES['柔和'])
        self.c = c
        style = ttk.Style(self)
        try:
            style.theme_use('clam')
        except Exception:
            pass
        self.configure(bg=c['bg'])
        style.configure('TFrame', background=c['bg'])
        style.configure('Card.TFrame', background=c['card'], relief='flat')
        style.configure('TLabel', background=c['bg'], foreground=c['text'], font=('Microsoft YaHei UI', 10))
        style.configure('Card.TLabel', background=c['card'], foreground=c['text'])
        style.configure('Sub.TLabel', background=c['card'], foreground=c['sub'])
        style.configure('Head.TLabel', background=c['card'], foreground=c['text'],
                        font=('Microsoft YaHei UI', 14, 'bold'))
        style.configure('TButton', background=c['accent'], foreground='#ffffff',
                        font=('Microsoft YaHei UI', 10), padding=(10, 6), borderwidth=0)
        style.map('TButton', background=[('active', c['accent'])])
        style.configure('Ghost.TButton', background=c['card'], foreground=c['accent'],
                        borderwidth=1, padding=(8, 4))
        style.configure('TCheckbutton', background=c['card'], foreground=c['text'])
        style.configure('TRadiobutton', background=c['card'], foreground=c['text'])
        style.configure('TEntry', fieldbackground='#ffffff', foreground=c['text'], padding=6)
        style.configure('TCombobox', fieldbackground='#ffffff', foreground=c['text'])
        scale = max(80, min(150, int(self.settings.get('fontScale', 100)))) / 100.0
        self.word_font = ('Segoe UI', int(round(40 * scale)), 'bold')
        self.base_font = ('Segoe UI', int(round(21 * scale)), 'bold')
        self.q_font = ('Microsoft YaHei UI', int(round(14 * scale)))

    # ---------- UI 框架 ----------
    def _build_ui(self):
        self.container = tk.Frame(self, bg=self.c['bg'])
        self.container.pack(fill='both', expand=True)
        self.frames = {}
        for name in ('home', 'quiz', 'lib', 'hist', 'settings'):
            f = tk.Frame(self.container, bg=self.c['bg'])
            f.grid(row=0, column=0, sticky='nsew')
            self.frames[name] = f
        self.container.grid_rowconfigure(0, weight=1)
        self.container.grid_columnconfigure(0, weight=1)
        self._build_home()
        self._build_quiz()
        self._build_lib()
        self._build_hist()
        self._build_settings()

    def show_frame(self, name):
        self.frames[name].tkraise()
        if name == 'home':
            self.show_home()
        elif name == 'lib':
            self.render_lib()
        elif name == 'hist':
            self.render_hist()
        elif name == 'settings':
            self.refresh_settings()

    def _card(self, parent, **kw):
        return tk.Frame(parent, bg=self.c['card'], highlightbackground=self.c['line'],
                        highlightthickness=1, bd=0, **kw)

    def _btn(self, parent, text, cmd, ghost=False, **kw):
        return ttk.Button(parent, text=text, command=cmd,
                          style='Ghost.TButton' if ghost else 'TButton', **kw)

    # ---------- 首页 ----------
    def _build_home(self):
        f = self.frames['home']
        wrap = tk.Frame(f, bg=self.c['bg'])
        wrap.pack(fill='both', expand=True, padx=28, pady=22)
        tk.Label(wrap, text='速记单词', bg=self.c['bg'], fg=self.c['text'],
                 font=('Microsoft YaHei UI', 28, 'bold')).pack(anchor='w')
        tk.Label(wrap, text=f'电脑便携版 v{VERSION} · 作者 The_Nana · 数据仅保存在本文件夹',
                 bg=self.c['bg'], fg=self.c['sub'], font=('Microsoft YaHei UI', 10)).pack(anchor='w', pady=(2, 16))
        self.stats_label = tk.Label(wrap, bg=self.c['bg'], fg=self.c['sub'],
                                    font=('Microsoft YaHei UI', 11))
        self.stats_label.pack(anchor='w', pady=(0, 16))
        grid = tk.Frame(wrap, bg=self.c['bg'])
        grid.pack(fill='x')
        mods = [('A', '英译中测试', '看英文单词，输入中文释义，附变形词推荐'),
                ('B', '变形辨析测试', '看变形词，输入中文释义，可点「显示原形」'),
                ('C', '中译英测试', '看中文释义，输入对应英文单词')]
        for i, (mode, title, desc) in enumerate(mods):
            card = self._card(grid)
            card.grid(row=0, column=i, sticky='nsew', padx=(0, 12))
            grid.grid_columnconfigure(i, weight=1)
            tk.Label(card, text=title, bg=self.c['card'], fg=self.c['text'],
                     font=('Microsoft YaHei UI', 15, 'bold')).pack(anchor='w', padx=18, pady=(18, 6))
            tk.Label(card, text=desc, bg=self.c['card'], fg=self.c['sub'],
                     wraplength=215, justify='left').pack(anchor='w', padx=18)
            self._btn(card, '开始测试', lambda m=mode: self.start_quiz(m)).pack(anchor='w', padx=18, pady=18)
        nav = tk.Frame(wrap, bg=self.c['bg'])
        nav.pack(fill='x', pady=(20, 0))
        self._btn(nav, '词库与隐藏词', lambda: self.show_frame('lib'), ghost=True).pack(side='left', padx=(0, 10))
        self._btn(nav, '历史记录', lambda: self.show_frame('hist'), ghost=True).pack(side='left', padx=(0, 10))
        self._btn(nav, '导出错题本 Excel', self.export_wrongbook, ghost=True).pack(side='left', padx=(0, 10))
        self._btn(nav, '设置', lambda: self.show_frame('settings'), ghost=True).pack(side='left')
        tk.Label(wrap, text='本软件使用 AI 软件进行编辑\nDeepseek Harness (DeepSeek-V4.1-Flash-1017 / DeepSeek-V4.1-Flash-1214)\nWorkBuddy (Hy4 flash / Hy4)',
                 bg=self.c['bg'], fg=self.c['sub'], justify='center',
                 font=('Microsoft YaHei UI', 9)).pack(side='bottom', fill='x', pady=(14, 0))

    def show_home(self):
        total = len(self.words)
        high = sum(1 for w in self.words if w['weight'] > 0.5)
        tests = len(self.history)
        ok = sum(r.get('correct', 0) for r in self.history)
        tot = sum(r.get('correct', 0) + r.get('wrong', 0) + r.get('skip', 0) for r in self.history)
        self.stats_label.config(text=f'累计测试 {tests} 次 · 平均正确率 {round(ok / tot * 100) if tot else 0}%'
                                     f' · 高权重词 {high} 个 · 词库 {total} 条（原形 {len(self.base_words)} 条）')

    # ---------- 测试页 ----------
    def _build_quiz(self):
        f = self.frames['quiz']
        wrap = tk.Frame(f, bg=self.c['bg'])
        wrap.pack(fill='both', expand=True, padx=28, pady=18)
        top = tk.Frame(wrap, bg=self.c['bg'])
        top.pack(fill='x')
        self._btn(top, '← 结束', self.end_quiz, ghost=True).pack(side='left')
        self.q_progress = tk.Label(top, bg=self.c['bg'], fg=self.c['text'], font=('Microsoft YaHei UI', 11))
        self.q_progress.pack(side='left', expand=True)
        self.q_weight = tk.Label(top, bg=self.c['bg'], fg=self.c['sub'], cursor='hand2',
                                 font=('Microsoft YaHei UI', 10))
        self.q_weight.pack(side='right')
        self.q_weight.bind('<Button-1>', lambda e: self.edit_weight())
        self.q_countdown = tk.Label(wrap, bg=self.c['bg'], fg=self.c['accent'],
                                    font=('Microsoft YaHei UI', 14, 'bold'))
        self.q_countdown.pack(pady=(6, 0))
        # 固定预留原形位置，避免点击「显示原形」后画面抖动
        self.q_base = tk.Label(wrap, text='', bg=self.c['bg'], fg=self.c['base'],
                               height=1, font=self.base_font)
        self.q_base.pack(fill='x', pady=(6, 0))
        self.q_word = tk.Label(wrap, text='', bg=self.c['bg'], fg=self.c['text'], font=self.word_font)
        self.q_word.pack(fill='x', pady=(6, 2))
        self.q_phonetic = tk.Label(wrap, text='', bg=self.c['bg'], fg=self.c['sub'],
                                   font=('Microsoft YaHei UI', 13))
        self.q_phonetic.pack(fill='x')
        row = tk.Frame(wrap, bg=self.c['bg'])
        row.pack(pady=(12, 8))
        self._btn(row, '朗读', self.speak_current, ghost=True).pack(side='left', padx=(0, 8))
        self.q_show_base = self._btn(row, '显示原形', self.show_base, ghost=True)
        self.q_show_base.pack(side='left')
        inp_row = tk.Frame(wrap, bg=self.c['bg'])
        inp_row.pack(fill='x', pady=(8, 0))
        self._btn(inp_row, '我不会', self.skip_answer, ghost=True).pack(side='left', padx=(0, 8))
        self.q_input = ttk.Entry(inp_row, font=('Microsoft YaHei UI', 14))
        self.q_input.pack(side='left', fill='x', expand=True, padx=(0, 8))
        self.q_input.bind('<Return>', lambda e: self.check_answer())
        self.q_check = self._btn(inp_row, '确定', self.check_answer)
        self.q_check.pack(side='left')
        self.q_answer_card = self._card(wrap)
        self.q_answer_title = tk.Label(self.q_answer_card, bg=self.c['card'], fg=self.c['text'],
                                       font=('Microsoft YaHei UI', 12, 'bold'))
        self.q_answer_title.pack(anchor='w', padx=14, pady=(12, 4))
        self.q_answer = tk.Label(self.q_answer_card, bg=self.c['card'], fg=self.c['text'],
                                 justify='left', font=self.q_font)
        self.q_answer.pack(anchor='w', padx=14)
        self.q_example = tk.Label(self.q_answer_card, bg=self.c['card'], fg=self.c['sub'],
                                  justify='left', font=('Microsoft YaHei UI', 10))
        self.q_example.pack(anchor='w', padx=14, pady=(6, 12))
        self.q_variant_card = self._card(wrap)
        self.q_variants = tk.Label(self.q_variant_card, bg=self.c['card'], fg=self.c['sub'],
                                   justify='left', font=('Microsoft YaHei UI', 10))
        self.q_variants.pack(anchor='w', padx=14, pady=12)
        self.q_next = self._btn(wrap, '下一题', self.next_question)
        self.q_next.pack(fill='x', pady=(10, 0))
        bottom = tk.Frame(wrap, bg=self.c['bg'])
        bottom.pack(fill='x', side='bottom', pady=(8, 0))
        self._btn(bottom, '☰ 回看已答', self.open_review, ghost=True).pack(side='left')

    def start_quiz(self, mode, kind=None, value=None, pool_words=None, retest=False):
        self.q = {
            'mode': mode,
            'kind': kind or ('time' if mode == 'A' else 'count'),
            'target': value or (self.settings['quizMinutes'] if (kind or ('time' if mode == 'A' else 'count')) == 'time'
                                else self.settings['quizCount']),
            'retest': retest,
            'pool': pool_words or (self.base_words if mode in ('A', 'C') else self.variant_words),
            'idx': 0, 'correct': 0, 'wrong': 0, 'skip': 0,
            'detail': [], 'words': [], 'answered': False, 'current': None,
            'startWeight': 0.5, 'idleSteps': 0, 'qStart': time.time(),
            'startTime': time.time(), 'endTime': 0, 'revealBase': False,
            'finished': False, 'interrupted': False,
        }
        if self.q['kind'] == 'time':
            self.q['endTime'] = time.time() + int(self.q['target']) * 60
        self.show_frame('quiz')
        self.next_question()

    def _restore_session(self):
        s = load_json('会话.json', None)
        if not s or not s.get('id') or not s.get('currentId'):
            return
        w = self.byid.get(s['currentId'])
        if not w:
            return
        self.q = {
            'mode': s['mode'], 'kind': s['kind'], 'target': s['target'],
            'retest': s.get('retest', False),
            'pool': [self.byid[i] for i in s.get('poolIds', []) if i in self.byid],
            'idx': s.get('idx', 0), 'correct': s.get('correct', 0),
            'wrong': s.get('wrong', 0), 'skip': s.get('skip', 0),
            'detail': s.get('detail', []), 'words': s.get('words', []),
            'answered': s.get('answered', False), 'current': w,
            'startWeight': s.get('startWeight', w['weight']),
            'idleSteps': s.get('idleSteps', 0), 'qStart': s.get('qStart', time.time()),
            'startTime': s.get('startTime', time.time()), 'endTime': s.get('endTime', 0),
            'revealBase': s.get('revealBase', False), 'finished': False, 'interrupted': False,
        }
        if not self.q['pool']:
            self.q['pool'] = [w]
        self.show_frame('quiz')
        self.render_question(restored=True)
        if self.q['answered']:
            self.reveal(self._last_result())
        elif self.q['revealBase']:
            self.apply_base_hint()

    def save_session(self):
        q = getattr(self, 'q', None)
        if not q or q['finished'] or not q.get('current'):
            return
        save_json('会话.json', {
            'id': 1, 'mode': q['mode'], 'kind': q['kind'], 'target': q['target'],
            'retest': q['retest'], 'poolIds': [w['id'] for w in q['pool']],
            'idx': q['idx'], 'correct': q['correct'], 'wrong': q['wrong'], 'skip': q['skip'],
            'detail': q['detail'], 'words': q['words'], 'answered': q['answered'],
            'currentId': q['current']['id'], 'startWeight': q['startWeight'],
            'idleSteps': q['idleSteps'], 'qStart': q['qStart'], 'startTime': q['startTime'],
            'endTime': q['endTime'], 'revealBase': q['revealBase'],
            'input': self.q_input.get(),
        })

    def clear_session(self):
        save_json('会话.json', None)

    def next_question(self):
        q = getattr(self, 'q', None)
        if not q or q['finished']:
            return
        if q['kind'] == 'count' and q['idx'] >= q['target']:
            self.end_quiz(False)
            return
        pool = q['pool']
        if q['retest']:
            if q['idx'] >= len(pool):
                self.end_quiz(False)
                return
            w = pool[q['idx']]
        else:
            use_w = q['mode'] != 'C' and not q['retest']
            avail = [x for x in pool if x.get('cooldown', 0) <= 0] or pool
            if use_w:
                weights = [max(0.01, x['weight']) for x in avail]
                w = random.choices(avail, weights=weights, k=1)[0]
            else:
                w = random.choice(avail)
        q['current'] = w
        q['answered'] = False
        q['idleSteps'] = 0
        q['qStart'] = time.time()
        q['startWeight'] = w['weight']
        q['revealBase'] = False
        if q['mode'] != 'C' and not q['retest']:
            w['cooldown'] = 1 + random.randrange(2)
            self.persist_word(w)
        self.render_question()
        self.save_session()

    def render_question(self, restored=False, input_text=''):
        q = self.q
        w = q['current']
        if not w:
            return
        q_text = self.meaning_display(w).split('\n')[0] if q['mode'] == 'C' else w['word']
        self.q_word.config(text=q_text)
        self.q_phonetic.config(text='' if q['mode'] == 'C' else (w.get('phonetic') or ''))
        self.q_progress.config(text=(f'倒计时测试 · 第 {q["idx"] + 1} 题'
                                     if q['kind'] == 'time' else f'正在答第 {q["idx"] + 1} 题 / 共 {q["target"]} 题'))
        self.update_weight_label()
        self.q_base.config(text='')
        self.q_show_base.pack(side='left')
        self.q_answer_card.pack_forget()
        self.q_variant_card.pack_forget()
        self.q_next.pack_forget()
        self.q_check.pack(side='left')
        self.q_input.config(state='normal')
        self.q_input.delete(0, 'end')
        self.q_input.insert(0, restored and input_text or '')
        self.q_answer_title.config(text='', fg=self.c['text'])
        self.q_answer.config(text='')
        self.q_example.config(text='')
        if q['mode'] == 'B' and w.get('baseId') and w['baseId'] in self.byid:
            self.q_show_base.pack(side='left')
        else:
            self.q_show_base.pack_forget()
        if not restored and self.settings.get('autoSpeak') and q['mode'] != 'C':
            self.speak_current()
        self.q_input.focus_set()

    def update_weight_label(self, prev=None):
        w = self.q.get('current')
        if not w:
            return
        s = f'权重 {w["weight"]:.3f}'
        if prev is not None and abs(w['weight'] - prev) > 0.0005:
            s += (' ↑' if w['weight'] > prev else ' ↓') + f'{abs(w["weight"] - prev):.3f}'
        self.q_weight.config(text=s)

    def apply_base_hint(self):
        w = self.q.get('current')
        base = self.byid.get(w.get('baseId')) if w else None
        if not base:
            return
        self.q_base.config(text='原形：' + base['word'])
        self.q_show_base.pack_forget()

    def show_base(self):
        q = self.q
        w = q['current']
        base = self.byid.get(w.get('baseId'))
        if not base or q['answered']:
            return
        if not q['revealBase'] and q['mode'] != 'C' and not q['retest']:
            prev = w['weight']
            w['weight'] = min(1, w['weight'] + (1 - w['weight']) * 0.2)
            self.persist_word(w)
            self.update_weight_label(prev)
        q['revealBase'] = True
        self.apply_base_hint()
        self.save_session()

    def speak_current(self):
        w = self.q.get('current')
        if not w:
            return
        self.tts.speak(w['word'], self.settings['rate'] / 100.0, self.settings['pitch'] / 100.0)

    def check_answer(self):
        q = self.q
        if q['answered'] or not q.get('current'):
            return
        w = q['current']
        inp = self.q_input.get().strip()
        ok = match_english(inp, w) if q['mode'] == 'C' else match_chinese(inp, w)
        if q['mode'] == 'B' and self.byid.get(w.get('baseId')):
            self.apply_base_hint()
            q['revealBase'] = True
        self.apply_idle_weight(final=True)
        q['answered'] = True
        q['idx'] += 1
        prev = w['weight']
        if not (q['mode'] == 'C' or q['retest']):
            if ok:
                w['weight'] = max(0, w['weight'] * 0.8)
            else:
                w['weight'] = min(1, w['weight'] + (1 - w['weight']) * 0.5)
                if inp and inp not in w['wrongInputs']:
                    w['wrongInputs'].append(inp)
            self.persist_word(w)
        st = self.stats.setdefault(w['id'], {'ok': 0, 'wrong': 0, 'skip': 0})
        if ok:
            q['correct'] += 1
            st['ok'] += 1
            q['detail'].append(w['word'] + ' 正确')
        else:
            q['wrong'] += 1
            st['wrong'] += 1
            q['detail'].append(w['word'] + ' 错误：' + inp)
        q['words'].append(w['word'])
        self.update_weight_label(prev)
        self.reveal(True if ok else False)
        self.save_session()

    def skip_answer(self):
        q = self.q
        if q['answered'] or not q.get('current'):
            return
        w = q['current']
        if q['mode'] == 'B' and self.byid.get(w.get('baseId')):
            self.apply_base_hint()
            q['revealBase'] = True
        self.apply_idle_weight(final=True)
        q['answered'] = True
        q['idx'] += 1
        q['skip'] += 1
        prev = w['weight']
        if not (q['mode'] == 'C' or q['retest']):
            w['weight'] = min(1, w['weight'] + (1 - w['weight']) * 0.6)
            self.persist_word(w)
        self.stats.setdefault(w['id'], {'ok': 0, 'wrong': 0, 'skip': 0})['skip'] += 1
        q['detail'].append(w['word'] + ' 不会')
        q['words'].append(w['word'])
        self.update_weight_label(prev)
        self.reveal(None)
        self.save_session()

    def _last_result(self):
        line = self.q['detail'][-1] if self.q['detail'] else ''
        if line.endswith(' 正确'):
            return True
        if line.endswith(' 不会'):
            return None
        return False

    def reveal(self, ok):
        q = self.q
        w = q['current']
        self.q_answer_title.config(text=('正确答案' if q['mode'] == 'C' else '正确翻译'),
                                   fg=self.c['ok'] if ok is True else (self.c['bad'] if ok is False else self.c['sub']))
        ans = w['word'] + '\n' + self.meaning_display(w) if q['mode'] == 'C' else self.meaning_display(w)
        if q['mode'] == 'C' and w.get('synonyms'):
            ans += '\n英文同义词：' + '、'.join(w['synonyms'])
        self.q_answer.config(text=ans)
        opt = self.settings.get('libOpt', [True] * 5)
        ex = []
        if opt[2] and self.example_display(w):
            ex.append(self.example_display(w))
        if opt[3] and w.get('synonyms'):
            ex.append('近义词：' + '、'.join(w['synonyms']))
        if opt[4] and w.get('antonyms'):
            ex.append('反义词：' + '、'.join(w['antonyms']))
        self.q_example.config(text='\n'.join(ex))
        self.q_answer_card.pack(fill='x', pady=(12, 0))
        if q['mode'] == 'A':
            vs = self.variants_of(w)
            if vs:
                lines = []
                for v in vs[:12]:
                    lines.append(f'{v["word"]}  {self.meaning_display(v).replace(chr(10), " / ")}')
                self.q_variants.config(text='变形词 / 相关词：\n' + '\n'.join(lines))
                self.q_variant_card.pack(fill='x', pady=(10, 0))
            else:
                self.q_variant_card.pack_forget()
        self.q_input.config(state='disabled')
        self.q_check.pack_forget()
        self.q_next.pack(fill='x', pady=(10, 0))

    def apply_idle_weight(self, final=False):
        q = getattr(self, 'q', None)
        if not q or q['answered'] or not q.get('current') or q['mode'] == 'C' or q['retest']:
            return
        if not self.settings.get('idleEnabled', True):
            return
        delay = int(self.settings.get('idleDelay', 10)) * 1000
        step = max(1, int(self.settings.get('idleStep', 3))) * 1000
        pct = int(self.settings.get('idlePercent', 5)) / 100.0
        max_steps = int(self.settings.get('idleMax', 6))
        elapsed = (time.time() - q['qStart']) * 1000
        if elapsed <= delay:
            return
        steps = min(max_steps, int((elapsed - delay) // step))
        if final:
            steps = min(max_steps, max(steps, q['idleSteps'] + 1))
        w = q['current']
        changed = False
        while q['idleSteps'] < steps:
            w['weight'] = min(1, w['weight'] + (1 - q['startWeight']) * pct)
            q['idleSteps'] += 1
            changed = True
        if changed:
            self.persist_word(w)
            self.update_weight_label()

    def edit_weight(self):
        w = self.q.get('current')
        if not w:
            return
        s = simpledialog.askstring('调节权重', f'本词权重（0-100），当前 {round(w["weight"] * 100)}：',
                                      initialvalue=str(round(w['weight'] * 100)), parent=self)
        if s is None:
            return
        try:
            n = int(s)
            assert 0 <= n <= 100
        except Exception:
            messagebox.showwarning('输入无效', '请输入 0–100 的整数')
            return
        prev = w['weight']
        w['weight'] = n / 100.0
        self.q['startWeight'] = w['weight']
        self.persist_word(w)
        self.update_weight_label(prev)
        self.save_session()

    def open_review(self):
        q = getattr(self, 'q', None)
        if not q or not q['words']:
            messagebox.showinfo('回看', '本轮还没有已答题目')
            return
        win = tk.Toplevel(self)
        win.title('回看已答题目')
        win.geometry('560x480')
        win.transient(self)
        tk.Label(win, text='仅显示本轮已答题目与正确释义（不可向后跳转）',
                 fg=self.c['sub'], font=('Microsoft YaHei UI', 10)).pack(anchor='w', padx=16, pady=12)
        box = tk.Frame(win, bg=self.c['card'])
        box.pack(fill='both', expand=True, padx=16)
        canvas = tk.Canvas(box, bg=self.c['card'], highlightthickness=0)
        sb = ttk.Scrollbar(box, orient='vertical', command=canvas.yview)
        inner = tk.Frame(canvas, bg=self.c['card'])
        inner.bind('<Configure>', lambda e: canvas.configure(scrollregion=canvas.bbox('all')))
        canvas.create_window((0, 0), window=inner, anchor='nw')
        canvas.configure(yscrollcommand=sb.set)
        canvas.pack(side='left', fill='both', expand=True)
        sb.pack(side='right', fill='y')
        for name in q['words']:
            w = self.byword.get(name)
            row = tk.Frame(inner, bg=self.c['card'])
            row.pack(fill='x', padx=12, pady=8)
            tk.Label(row, text=name, bg=self.c['card'], fg=self.c['text'],
                     font=('Segoe UI', 13, 'bold')).pack(anchor='w')
            tk.Label(row, text=self.meaning_display(w) if w else '',
                     bg=self.c['card'], fg=self.c['sub'], justify='left').pack(anchor='w')
        ttk.Button(win, text='关闭', command=win.destroy).pack(pady=12)

    def _tick(self):
        q = getattr(self, 'q', None)
        if q and not q['finished']:
            if q['kind'] == 'time' and q['endTime']:
                remain = max(0, int(q['endTime'] - time.time()))
                self.q_countdown.config(text=f'倒计时 {remain // 60:02d}:{remain % 60:02d}')
                if remain <= 0:
                    self.end_quiz(False)
            if not q['answered']:
                self.apply_idle_weight()
        self.after(1000, self._tick)

    def end_quiz(self, finished=False):
        q = getattr(self, 'q', None)
        if not q or q['finished']:
            self.show_frame('home')
            return
        q['finished'] = True
        if finished and q.get('current') and not q['answered']:
            q['current']['weight'] = q['startWeight']
            self.persist_word(q['current'])
        self.tts.stop()
        for w in self.words:
            if w.get('cooldown', 0) > 0:
                w['cooldown'] -= 1
                self.persist_word(w)
        self.clear_session()
        if q['words']:
            total = q['target'] if q['kind'] == 'time' else q['target']
            rec = {
                'ts': time.strftime('%Y/%m/%d %H:%M:%S'),
                'mode': q['mode'], 'total': total, 'answered': q['idx'],
                'correct': q['correct'], 'wrong': q['wrong'], 'skip': q['skip'],
                'seconds': int(time.time() - q['startTime']),
                'words': q['words'][:], 'detail': '\n'.join(q['detail']),
            }
            self.history.insert(0, rec)
            self.history = self.history[:300]
            save_json('历史.json', self.history)
        self.persist_all()
        self.show_frame('home')

    # ---------- 词库页 ----------
    def _build_lib(self):
        f = self.frames['lib']
        wrap = tk.Frame(f, bg=self.c['bg'])
        wrap.pack(fill='both', expand=True, padx=24, pady=16)
        top = tk.Frame(wrap, bg=self.c['bg'])
        top.pack(fill='x')
        self._btn(top, '← 首页', lambda: self.show_frame('home'), ghost=True).pack(side='left', padx=(0, 12))
        self.lib_mode = tk.StringVar(value='原型')
        ttk.Radiobutton(top, text='单词原型', variable=self.lib_mode, value='原型',
                        command=self.render_lib).pack(side='left')
        ttk.Radiobutton(top, text='变形词', variable=self.lib_mode, value='变形',
                        command=self.render_lib).pack(side='left')
        self.lib_search = ttk.Entry(top, width=24)
        self.lib_search.pack(side='right', padx=(8, 0))
        self.lib_search.bind('<KeyRelease>', lambda e: self.render_lib())
        self.lib_count = tk.Label(top, bg=self.c['bg'], fg=self.c['sub'])
        self.lib_count.pack(side='right')
        opts = tk.Frame(wrap, bg=self.c['bg'])
        opts.pack(fill='x', pady=6)
        self.lib_vars = []
        for i, label in enumerate(['音标', '中文释义', '例句', '近义词', '反义词']):
            v = tk.BooleanVar(value=self.settings['libOpt'][i])
            v.trace_add('write', lambda *a: self._save_lib_opts())
            ttk.Checkbutton(opts, text=label, variable=v).pack(side='left', padx=(0, 10))
            self.lib_vars.append(v)
        self._btn(opts, '隐藏词管理', self.open_hidden_manager, ghost=True).pack(side='right')
        self._btn(opts, '导出错题本', self.export_wrongbook, ghost=True).pack(side='right', padx=(0, 8))
        body = self._card(wrap)
        body.pack(fill='both', expand=True)
        self.lib_canvas = tk.Canvas(body, bg=self.c['card'], highlightthickness=0)
        sb = ttk.Scrollbar(body, orient='vertical', command=self.lib_canvas.yview)
        self.lib_inner = tk.Frame(self.lib_canvas, bg=self.c['card'])
        self.lib_inner.bind('<Configure>', lambda e: self.lib_canvas.configure(scrollregion=self.lib_canvas.bbox('all')))
        self.lib_canvas.create_window((0, 0), window=self.lib_inner, anchor='nw')
        self.lib_canvas.configure(yscrollcommand=sb.set)
        self.lib_canvas.pack(side='left', fill='both', expand=True)
        sb.pack(side='right', fill='y')

    def _save_lib_opts(self):
        self.settings['libOpt'] = [v.get() for v in self.lib_vars]
        save_json('设置.json', self.settings)
        self.render_lib()

    def render_lib(self):
        if not hasattr(self, 'lib_canvas'):
            return
        q = self.lib_search.get().strip().lower()
        arr = self.base_words if self.lib_mode.get() == '原型' else self.variant_words
        arr = [w for w in arr if not q or q in w['word'].lower() or q in str(w.get('meaningRaw', '')).lower()]
        self.lib_count.config(text=f'共 {len(arr)} 条')
        for child in self.lib_inner.winfo_children():
            child.destroy()
        opt = [v.get() for v in self.lib_vars]
        for w in arr[:300]:
            row = tk.Frame(self.lib_inner, bg=self.c['card'])
            row.pack(fill='x', padx=14, pady=7)
            head = tk.Frame(row, bg=self.c['card'])
            head.pack(fill='x')
            tk.Label(head, text=w['word'], bg=self.c['card'], fg=self.c['text'],
                     font=('Segoe UI', 12, 'bold')).pack(side='left')
            tk.Label(head, text=f'  权重 {w["weight"]:.3f}', bg=self.c['card'],
                     fg=self.c['sub']).pack(side='left')
            txts = []
            if opt[0] and w.get('phonetic'):
                txts.append(w['phonetic'])
            if opt[1]:
                txts.append(self.meaning_display(w))
            if opt[2] and w.get('example'):
                txts.append(self.example_display(w))
            if opt[3] and w.get('synonyms'):
                txts.append('近义词：' + '、'.join(w['synonyms']))
            if opt[4] and w.get('antonyms'):
                txts.append('反义词：' + '、'.join(w['antonyms']))
            if txts:
                tk.Label(row, text='\n'.join(txts), bg=self.c['card'], fg=self.c['sub'],
                         justify='left').pack(anchor='w')

    def open_hidden_manager(self):
        win = tk.Toplevel(self)
        win.title('隐藏词管理')
        win.geometry('520x440')
        wins = [w for w in self.words if w['id'] in self.hidden]
        tk.Label(win, text=f'共 {len(wins)} 个隐藏词，勾选后可批量恢复或彻底删除',
                 fg=self.c['sub']).pack(anchor='w', padx=14, pady=10)
        box = tk.Frame(win, bg=self.c['card'])
        box.pack(fill='both', expand=True, padx=14)
        canvas = tk.Canvas(box, bg=self.c['card'], highlightthickness=0)
        sb = ttk.Scrollbar(box, orient='vertical', command=canvas.yview)
        inner = tk.Frame(canvas, bg=self.c['card'])
        inner.bind('<Configure>', lambda e: canvas.configure(scrollregion=canvas.bbox('all')))
        canvas.create_window((0, 0), window=inner, anchor='nw')
        canvas.configure(yscrollcommand=sb.set)
        canvas.pack(side='left', fill='both', expand=True)
        sb.pack(side='right', fill='y')
        sel = {}

        def restore():
            ids = [i for i, v in sel.items() if v.get()]
            if not ids:
                return
            self.hidden.difference_update(ids)
            self._load_words()
            self.persist_all()
            win.destroy()
            self.render_lib()

        def purge():
            ids = [i for i, v in sel.items() if v.get()]
            if not ids or not messagebox.askyesno('确认', f'彻底删除 {len(ids)} 个词条？此操作不可恢复。', parent=win):
                return
            self.deleted.extend(ids)
            self.hidden.difference_update(ids)
            self._load_words()
            save_json('删除词.json', self.deleted)
            self.persist_all()
            win.destroy()
            self.render_lib()

        for w in wins:
            v = tk.BooleanVar(value=False)
            sel[w['id']] = v
            ttk.Checkbutton(inner, text=f'{w["word"]}  —  {self.meaning_display(w).splitlines()[0] if self.meaning_display(w) else ""}',
                            variable=v).pack(anchor='w', padx=10, pady=3)
        bar = tk.Frame(win)
        bar.pack(fill='x', pady=10)
        self._btn(bar, '批量恢复', restore, ghost=True).pack(side='left', padx=14)
        self._btn(bar, '批量彻底删除', purge).pack(side='right', padx=14)

    # ---------- 历史页 ----------
    def _build_hist(self):
        f = self.frames['hist']
        wrap = tk.Frame(f, bg=self.c['bg'])
        wrap.pack(fill='both', expand=True, padx=24, pady=16)
        top = tk.Frame(wrap, bg=self.c['bg'])
        top.pack(fill='x')
        self._btn(top, '← 首页', lambda: self.show_frame('home'), ghost=True).pack(side='left')
        self.hist_canvas = tk.Canvas(wrap, bg=self.c['bg'], highlightthickness=0)
        sb = ttk.Scrollbar(wrap, orient='vertical', command=self.hist_canvas.yview)
        self.hist_inner = tk.Frame(self.hist_canvas, bg=self.c['bg'])
        self.hist_inner.bind('<Configure>', lambda e: self.hist_canvas.configure(scrollregion=self.hist_canvas.bbox('all')))
        self.hist_canvas.create_window((0, 0), window=self.hist_inner, anchor='nw')
        self.hist_canvas.configure(yscrollcommand=sb.set)
        self.hist_canvas.pack(side='left', fill='both', expand=True, pady=(10, 0))
        sb.pack(side='right', fill='y', pady=(10, 0))

    def render_hist(self):
        if not hasattr(self, 'hist_inner'):
            return
        for c in self.hist_inner.winfo_children():
            c.destroy()
        if not self.history:
            tk.Label(self.hist_inner, text='暂无历史记录', bg=self.c['bg'], fg=self.c['sub']).pack(pady=30)
            return
        modes = {'A': '英译中', 'B': '变形辨析', 'C': '中译英'}
        for rec in self.history:
            card = self._card(self.hist_inner)
            card.pack(fill='x', pady=5)
            tot = rec['correct'] + rec['wrong'] + rec['skip']
            rate = round(rec['correct'] / tot * 100) if tot else 0
            line = (f'{rec["ts"]}   {modes.get(rec["mode"], rec["mode"])}   '
                    f'答 {rec["answered"]}/{rec["total"]} 题 · 正确率 {rate}% · 用时 {rec["seconds"]} 秒')
            tk.Label(card, text=line, bg=self.c['card'], fg=self.c['text'],
                     font=('Microsoft YaHei UI', 11)).pack(side='left', padx=14, pady=12)
            self._btn(card, '详情 / 重测', lambda r=rec: self.open_hist_detail(r), ghost=True).pack(side='right', padx=12)

    def open_hist_detail(self, rec):
        win = tk.Toplevel(self)
        win.title('本轮详情')
        win.geometry('560x500')
        tk.Label(win, text=f'{rec["ts"]} · 共 {rec["total"]} 题 · 正确 {rec["correct"]} / 错误 {rec["wrong"]} / 不会 {rec["skip"]}',
                 fg=self.c['sub']).pack(anchor='w', padx=14, pady=10)
        opts = tk.Frame(win)
        opts.pack(fill='x', padx=14)
        ov = [tk.BooleanVar(value=True) for _ in range(4)]
        for i, label in enumerate(['单词', '正确释义', '变形词', '错写翻译']):
            ttk.Checkbutton(opts, text=label, variable=ov[i]).pack(side='left', padx=(0, 8))
        body = tk.Frame(win, bg=self.c['card'])
        body.pack(fill='both', expand=True, padx=14, pady=8)
        canvas = tk.Canvas(body, bg=self.c['card'], highlightthickness=0)
        sb = ttk.Scrollbar(body, orient='vertical', command=canvas.yview)
        inner = tk.Frame(canvas, bg=self.c['card'])
        inner.bind('<Configure>', lambda e: canvas.configure(scrollregion=canvas.bbox('all')))
        canvas.create_window((0, 0), window=inner, anchor='nw')
        canvas.configure(yscrollcommand=sb.set)
        canvas.pack(side='left', fill='both', expand=True)
        sb.pack(side='right', fill='y')

        def redraw():
            for c in inner.winfo_children():
                c.destroy()
            for line in str(rec.get('detail', '')).split('\n'):
                if not line.strip():
                    continue
                parts = line.rsplit(' ', 1)
                name = parts[0]
                status = parts[1] if len(parts) > 1 else ''
                w = self.byword.get(name)
                segs = []
                if ov[0].get():
                    segs.append(name + ('  ✓' if status == '正确' else ('  —' if status == '不会' else '  ✗')))
                if ov[1].get() and w:
                    segs.append(self.meaning_display(w))
                if ov[2].get() and w:
                    vs = self.variants_of(w)
                    if vs:
                        segs.append('变形词：' + '、'.join(v['word'] for v in vs[:10]))
                if ov[3].get() and status.startswith('错误：'):
                    segs.append('错写：' + status.split('：', 1)[1])
                tk.Label(inner, text='\n'.join(segs), bg=self.c['card'], fg=self.c['text'],
                         justify='left', anchor='w').pack(fill='x', padx=10, pady=6)

        for v in ov:
            v.trace_add('write', lambda *a: redraw())
        redraw()
        bar = tk.Frame(win)
        bar.pack(fill='x', pady=10)
        self._btn(bar, '重测本轮', lambda: (win.destroy(), self.start_quiz(
            rec['mode'], kind='count', value=len(rec['words']),
            pool_words=[self.byword[n] for n in rec['words'] if n in self.byword], retest=True)),
            ghost=True).pack(side='left', padx=14)
        self._btn(bar, '关闭', win.destroy).pack(side='right', padx=14)

    def export_wrongbook(self):
        base_rows, var_rows = [], []
        for w in self.words:
            if w['weight'] <= 0.5:
                continue
            st = self.stats.get(w['id'], {'ok': 0, 'wrong': 0, 'skip': 0})
            row = (w['word'], self.meaning_display(w), self.example_display(w),
                   '\n'.join(w.get('wrongInputs') or []),
                   st['ok'], st['wrong'], st['skip'])
            (base_rows if w.get('isBase') else var_rows).append(row)
        if not base_rows and not var_rows:
            messagebox.showinfo('导出错题本', '当前没有权重大于 0.5 的单词')
            return
        path = filedialog.asksaveasfilename(
            title='导出错题本 Excel', initialfile=f'速记单词_错题本_{time.strftime("%Y%m%d")}.xlsx',
            defaultextension='.xlsx', filetypes=[('Excel 工作簿', '*.xlsx')])
        if not path:
            return
        try:
            export_wrongbook(path, base_rows, var_rows)
            messagebox.showinfo('导出成功', f'已导出 {len(base_rows) + len(var_rows)} 条（权重 > 0.5）\n{path}')
        except Exception as e:
            messagebox.showerror('导出失败', str(e))

    # ---------- 设置页 ----------
    def _build_settings(self):
        f = self.frames['settings']
        wrap = tk.Frame(f, bg=self.c['bg'])
        wrap.pack(fill='both', expand=True, padx=28, pady=18)
        top = tk.Frame(wrap, bg=self.c['bg'])
        top.pack(fill='x')
        self._btn(top, '← 首页', lambda: self.show_frame('home'), ghost=True).pack(side='left')
        tk.Label(top, text='设置', bg=self.c['bg'], fg=self.c['text'],
                 font=('Microsoft YaHei UI', 16, 'bold')).pack(side='left', padx=14)
        card = self._card(wrap)
        card.pack(fill='both', expand=True, pady=(14, 0))
        self.set_inner = tk.Frame(card, bg=self.c['card'])
        self.set_inner.pack(fill='both', expand=True, padx=20, pady=16)
        tk.Label(wrap, text='本软件使用 AI 软件进行编辑\nDeepseek Harness (DeepSeek-V4.1-Flash-1017 / DeepSeek-V4.1-Flash-1214)\nWorkBuddy (Hy4 flash / Hy4)',
                 bg=self.c['bg'], fg=self.c['sub'], justify='center',
                 font=('Microsoft YaHei UI', 9)).pack(fill='x', pady=(10, 0))

    def refresh_settings(self):
        for c in self.set_inner.winfo_children():
            c.destroy()
        s = self.settings
        row = 0

        def add(label, widget):
            nonlocal row
            tk.Label(self.set_inner, text=label, bg=self.c['card'], fg=self.c['text'],
                     width=18, anchor='w').grid(row=row, column=0, sticky='w', pady=7)
            widget.grid(row=row, column=1, sticky='w', pady=7)
            row += 1

        def changed(k, v):
            self.settings[k] = v
            self._apply_theme()
            self.persist_all()

        th = ttk.Combobox(self.set_inner, values=list(THEMES), width=12, state='readonly')
        th.set(s['theme'])
        th.bind('<<ComboboxSelected>>', lambda e: changed('theme', th.get()))
        add('主题配色', th)

        def mk_scale(key, from_, to, label_fmt):
            fr = tk.Frame(self.set_inner, bg=self.c['card'])
            lab = tk.Label(fr, bg=self.c['card'], fg=self.c['sub'])
            sc = ttk.Scale(fr, from_=from_, to=to, orient='horizontal', length=220,
                           command=lambda v: (self.settings.update({key: int(round(float(v)))}),
                                              lab.config(text=label_fmt(int(round(float(v))))),
                                              self._apply_theme(), self.persist_all()))
            sc.set(s[key])
            lab.config(text=label_fmt(s[key]))
            sc.pack(side='left')
            lab.pack(side='left', padx=10)
            return fr

        add('界面字号', mk_scale('fontScale', 80, 150, lambda v: f'{v}%'))
        add('朗读语速', mk_scale('rate', 50, 200, lambda v: f'{v}%'))
        add('朗读音调', mk_scale('pitch', 50, 200, lambda v: f'{v / 100:.2f}×'))

        presets = tk.Frame(self.set_inner, bg=self.c['card'])
        for i, (name, v) in enumerate([('预设一', 100), ('预设二', 112), ('预设三', 125), ('预设四', 140)]):
            self._btn(presets, name, lambda val=v: (self.settings.update({'pitch': val}),
                                                    self.persist_all(), self.refresh_settings()),
                      ghost=True).pack(side='left', padx=(0, 6))
            presets.grid(row=row, column=1, sticky='w', pady=(0, 8))
        row += 1

        def chk(label, key):
            v = tk.BooleanVar(value=s.get(key, False))
            v.trace_add('write', lambda *a: changed(key, v.get()))
            return ttk.Checkbutton(self.set_inner, text=label, variable=v)

        add('自动朗读', chk('进入题目后自动朗读', 'autoSpeak'))
        add('空闲加权', chk('超时未答逐步提高权重', 'idleEnabled'))
        add('空闲等待', mk_scale('idleDelay', 1, 60, lambda v: f'{v} 秒后开始'))
        add('加权间隔', mk_scale('idleStep', 1, 10, lambda v: f'每 {v} 秒'))
        add('每次加幅', mk_scale('idlePercent', 1, 20, lambda v: f'{v}%'))
        add('最多次数', mk_scale('idleMax', 1, 20, lambda v: f'{v} 次'))
        add('单次题数', mk_scale('quizCount', 5, 100, lambda v: f'{v} 题'))
        add('计时分钟', mk_scale('quizMinutes', 1, 60, lambda v: f'{v} 分钟'))

        test = tk.Frame(self.set_inner, bg=self.c['card'])
        self._btn(test, '试听 Hello! Welcome to Swift Words.',
                  lambda: self.tts.speak('Hello! Welcome to Swift Words.',
                                         s['rate'] / 100.0, s['pitch'] / 100.0), ghost=True).pack(side='left')
        self._btn(test, '打开数据文件夹', lambda: os.startfile(DATA), ghost=True).pack(side='left', padx=10)
        add('语音与数据', test)


def main():
    app = App()
    app.protocol('WM_DELETE_WINDOW', lambda: (app.persist_all(), app.tts.stop(), app.destroy()))
    app.mainloop()


if __name__ == '__main__':
    main()
