import os
import re

# Find all packages, classes, objects, enums, functions, vals in app/src/main/java
definitions = {}
files = []
for root, dirs, fnames in os.walk("app/src/main/java"):
    for f in fnames:
        if f.endswith(".kt") or f.endswith(".java"):
            files.append(os.path.join(root, f))

# Extract declared package and top-level definitions from each file
package_by_file = {}
classes_by_package = {}
all_declared_symbols = set()

for path in files:
    with open(path, "r", encoding="utf-8") as f:
        content = f.read()
    
    pkg_match = re.search(r"^\s*package\s+([\w\.]+)", content, re.MULTILINE)
    pkg = pkg_match.group(1) if pkg_match else ""
    package_by_file[path] = pkg
    
    # find top-level and inner classes, interfaces, objects, enums
    class_matches = re.findall(r"(?:class|interface|object|enum\s+class)\s+([A-Za-z0-9_]+)", content)
    for c in class_matches:
        all_declared_symbols.add(c)
        full = f"{pkg}.{c}" if pkg else c
        all_declared_symbols.add(full)
        classes_by_package.setdefault(pkg, set()).add(c)
        
    # find functions
    fun_matches = re.findall(r"fun\s+(?:<[^>]+>\s+)?(?:[A-Za-z0-9_<>,\.\s]+\.)?([A-Za-z0-9_]+)\s*\(", content)
    for fn in fun_matches:
        all_declared_symbols.add(fn)
        full = f"{pkg}.{fn}" if pkg else fn
        all_declared_symbols.add(full)

print(f"Total files: {len(files)}, Total symbols declared: {len(all_declared_symbols)}")

# Now check each file for unresolved imports from com.example.*
unresolved_imports = []
for path in files:
    with open(path, "r", encoding="utf-8") as f:
        lines = f.readlines()
    for l_no, line in enumerate(lines, 1):
        line = line.strip()
        if line.startswith("import com.example."):
            m = re.match(r"import\s+(com\.example\.[\w\.]+)(?:\s+as\s+\w+)?", line)
            if m:
                sym = m.group(1)
                # If sym is wildcard or ends with symbol
                if sym.endswith(".*"):
                    pkg_prefix = sym[:-2]
                    if pkg_prefix not in classes_by_package and not any(p.startswith(pkg_prefix) for p in classes_by_package):
                        unresolved_imports.append((path, l_no, sym))
                else:
                    leaf = sym.split(".")[-1]
                    if leaf not in all_declared_symbols and sym not in all_declared_symbols:
                        unresolved_imports.append((path, l_no, sym))

print(f"Unresolved com.example imports: {len(unresolved_imports)}")
for path, l_no, sym in unresolved_imports:
    print(f"  {path}:{l_no}: {sym}")
