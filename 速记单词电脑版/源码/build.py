# -*- coding: utf-8 -*-
"""构建免安装便携版（PyInstaller onedir，独立 _internal 运行库）。"""
import os
import shutil
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
DIST = os.path.join(ROOT, '便携版')
BUILD = os.path.join(ROOT, '打包')
LIBS = r'D:\APP\AI APP\python_libs'
PY = r'C:\Users\32499\AppData\Local\Programs\Python\Python312\python.exe'

env = dict(os.environ)
env['PYTHONPATH'] = LIBS + os.pathsep + env.get('PYTHONPATH', '')

cmd = [
    PY, '-m', 'PyInstaller', '--noconfirm', '--clean', '--windowed',
    '--name', '速记单词',
    '--contents-directory', '_internal',
    '--icon', os.path.join(HERE, 'icon.ico'),
    '--distpath', os.path.join(BUILD, 'dist'),
    '--workpath', os.path.join(BUILD, 'work'),
    '--specpath', BUILD,
    '--add-data', os.path.join(ROOT, '便携版', '词库', 'words.json') + ';词库',
    '--add-data', os.path.join(ROOT, '便携版', '词库', '同义组.json') + ';词库',
    os.path.join(HERE, 'main.py'),
]
print('run:', ' '.join(cmd))
subprocess.run(cmd, check=True, env=env, cwd=HERE)

src = os.path.join(BUILD, 'dist', '速记单词')
for name in os.listdir(src):
    s = os.path.join(src, name)
    d = os.path.join(DIST, name)
    if os.path.isdir(s):
        if os.path.exists(d):
            shutil.rmtree(d)
        shutil.copytree(s, d)
    else:
        shutil.copy2(s, d)
os.makedirs(os.path.join(DIST, '词库'), exist_ok=True)
os.makedirs(os.path.join(DIST, '数据'), exist_ok=True)
print('portable ready:', DIST)
