#!/usr/bin/env python3
"""Fails when a list of three or more in user-facing text has no comma before its last "and" or "or"."""
import re
import subprocess
import sys

# A comma, one more item without a comma, then "and"/"or" with no comma in front of it.
LIST = re.compile(r',\s+(?:(?!,|\.\s|[;:!?]|\band\b|\bor\b)[^"\n]){1,200}?\s(and|or)\s')
FILES = re.compile(r'^(CHANGELOG\.md|README\.md|NOTICE|PATCHES\.md|patches-list\.json|patches/build\.gradle\.kts|'
                   r'patches/src/main/kotlin/.*\.kt|extensions/.*\.(java|xml)|extensions/.*/translations/en\.json|'
                   r'docs/.*\.md|\.github/ISSUE_TEMPLATE/.*\.yml)$')
# Sentences the pattern matches that are not lists. Add one only after reading it.
NOT_LISTS = [
    'if your phone has one, stays and opens',
    'check that all 15 GitHub and 4 SwiftKey',
    'unread titles are bold and read notifications',
    'reorder and hide Home sections',
    'pop-up shows the details with Copy and Report',
    'which shows the page with the repository',
    'which shows the picture without running',
    'under its stars and forks',
    'as part of the product or project name',
    'analytics and crash reports off',
    'leaves out um and uh',
    'app font and code font',
    'file and release downloads',
    'Home Favorites and Shortcuts',
    'person obtaining a copy',
    'mic_on.ogg and mic_off.ogg',
    'lb_voice_open.ogg and lb_voice_success.ogg',
    'it works offline and your voice',
    'buttons for the previous and next match',
    'settings import and export, and',
    'the Top Weather News and Trending Today',
    'adds undo and redo, and more',
    'never stock or patched',
    'release page and assets',
    'inspect the live release and tag',
    'partial or invalid data',
    'escalate and prepare',
    'the repository owner and respect',
    'do not rebase or rerun',
]
# Instructions sent to the language model; nobody reads them on screen.
SKIP = {'extensions/swiftkey/src/main/java/app/mtndalepatches/extension/swiftkey/tidy/Cloudflare.java'}


def texts(path):
    source = open(path, encoding='utf-8', errors='replace').read()
    if path.endswith(('.kt', '.java', '.kts')):
        source = re.sub(r'"\s*\+\s*\n?\s*"', '', source)
        for match in re.finditer(r'"""(.*?)"""|"((?:\\.|[^"\\\n])*)"', source, re.S):
            # Triple-quoted strings are injected code here (JavaScript and smali), not text anyone reads.
            yield match.group(2) or ''
    else:
        yield from source.split('\n')


def main():
    bad = []
    for path in subprocess.check_output(['git', 'ls-files'], text=True).splitlines():
        if not FILES.match(path) or path in SKIP:
            continue
        for text in texts(path):
            for match in LIST.finditer(text):
                around = text[max(0, match.start() - 80):match.end() + 80]
                if not any(phrase in around for phrase in NOT_LISTS):
                    bad.append(f'{path}: ...{around}...')
    if bad:
        print('Missing Oxford comma:\n' + '\n'.join(bad))
        return 1
    print('Oxford commas: OK')
    return 0


if __name__ == '__main__':
    sys.exit(main())
