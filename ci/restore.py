"""Extract only app source files from the pinned 2.0.15 snapshot, never run its shell."""
from pathlib import Path
import hashlib
import re
import sys
import textwrap

snapshot = Path(sys.argv[1]).read_text()
dest = Path(sys.argv[2])
dest.mkdir()
for name, marker, raw in re.findall(r"cat > (\S+) << '(\w+)'\n(.*?)\n          \2", snapshot, re.S):
    path = dest / name
    if not path.resolve().is_relative_to(dest.resolve()):
        raise ValueError("unexpected output path")
    content = textwrap.dedent(raw) + "\n"
    if name == "app/build.gradle.kts":
        content = content[:content.index("    signingConfigs {")] + content[content.index("    buildTypes {"):]
        content = content.replace('            signingConfig = signingConfigs.getByName("release")\n', '')
        content = content.replace('versionName = "2.0.$buildNumber"', 'versionName = "2.0.15-restore"')
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content)

activity = dest / "app/src/main/java/com/dcard/lite/MainActivity.java"
if hashlib.sha256(activity.read_bytes()).hexdigest() != "bc4b2658f9f5209ae5666c28b51eb5bd7062a97118574858e93896090d845e34":
    raise ValueError("Unexpected v2.0.15 source")
print("Original v2.0.15 Java source verified")
