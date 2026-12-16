import os
import sys

def check_brackets(filepath):
    with open(filepath, "r", encoding="utf-8") as f:
        content = f.read()
    stack = []
    pairs = {")": "(", "}": "{", "]": "["}
    in_block_comment = False
    in_string = False
    in_multiline_string = False
    
    i = 0
    n = len(content)
    line_no = 1
    col_no = 0
    while i < n:
        c = content[i]
        col_no += 1
        if c == "\n":
            line_no += 1
            col_no = 0
            
        if in_block_comment:
            if c == "*" and i + 1 < n and content[i+1] == "/":
                in_block_comment = False
                i += 2
                col_no += 1
                continue
            i += 1
            continue
            
        if in_multiline_string:
            if c == '"' and i + 2 < n and content[i+1] == '"' and content[i+2] == '"':
                in_multiline_string = False
                i += 3
                col_no += 2
                continue
            i += 1
            continue
            
        if in_string:
            if c == "\\":
                i += 2
                col_no += 1
                continue
            if c == '"':
                in_string = False
                i += 1
                continue
            i += 1
            continue

        # Comments
        if c == "/" and i + 1 < n:
            if content[i+1] == "/":
                while i < n and content[i] != "\n":
                    i += 1
                continue
            elif content[i+1] == "*":
                in_block_comment = True
                i += 2
                col_no += 1
                continue
                
        # Strings
        if c == '"':
            if i + 2 < n and content[i+1] == '"' and content[i+2] == '"':
                in_multiline_string = True
                i += 3
                col_no += 2
                continue
            else:
                in_string = True
                i += 1
                continue
        if c == "'":
            i += 1
            if i < n and content[i] == "\\":
                i += 1
                if i < n and content[i] == 'u':
                    i += 5  # \u1234
                else:
                    i += 1  # \n, \', \\, etc.
            else:
                i += 1
            if i < n and content[i] == "'":
                i += 1
            continue
            
        if c in "({[":
            stack.append((c, line_no, col_no))
        elif c in ")}]":
            expected = pairs[c]
            if not stack:
                print(f"{filepath}:{line_no}:{col_no}: Unmatched closing {c}")
                return False
            actual, l, cl = stack.pop()
            if actual != expected:
                print(f"{filepath}:{line_no}:{col_no}: Mismatched {c}, opened with {actual} at {l}:{cl}")
                return False
        i += 1
        
    if stack:
        for actual, l, cl in stack:
            print(f"{filepath}:{l}:{cl}: Unclosed {actual}")
        return False
    return True

errors = 0
for root, dirs, files in os.walk("app/src/main/java"):
    for file in files:
        if file.endswith(".kt"):
            p = os.path.join(root, file)
            if not check_brackets(p):
                errors += 1
print(f"Total bracket syntax errors: {errors}")
