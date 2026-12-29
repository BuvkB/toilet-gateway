#!/usr/bin/env python3
"""Generate WebUi.java and WebConfigUi.java from webui/*.html (Java 8 / minSdk 23 compatible)."""
import json, os
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PKG_DIR = os.path.join(ROOT, "app", "src", "main", "java", "com", "toiletbridge")
JAVA_HEAD = "package com.toiletbridge;"

def gen(java_cls, html_rel):
    with open(os.path.join(ROOT, "webui", html_rel), encoding="utf-8") as f:
        lines = f.read().splitlines()
    out = [JAVA_HEAD, "", "/** Auto-generated from webui/" + html_rel + " by scripts/gen_webui_java.py. */",
           "public final class " + java_cls + " {", "    private static final String[] LINES = {"]
    for i, ln in enumerate(lines):
        out.append("        " + json.dumps(ln, ensure_ascii=False) + ("," if i < len(lines) - 1 else ""))
    out += ["    };",
            "    public static String html() { StringBuilder sb = new StringBuilder(); for (String l : LINES) sb.append(l).append('\\n'); return sb.toString(); }",
            "}", ""]
    with open(os.path.join(PKG_DIR, java_cls + ".java"), "w", encoding="utf-8") as f:
        f.write("\n".join(out))
    print("Generated", java_cls + ".java", "from", html_rel, "(" + str(len(lines)) + " lines)")

if __name__ == "__main__":
    gen("WebUi", "index.html")
    gen("WebConfigUi", "settings.html")