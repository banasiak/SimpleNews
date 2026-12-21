#!/usr/bin/env python3
"""Finds things on the phone's screen for screenshots.sh, through uiautomator.

  ui.py wait <label> [seconds]   waits until an element with this text or description shows
  ui.py tap <label>              taps the first element with this text or description

Exits non-zero when the element isn't there. ANDROID_SERIAL picks the phone, like adb.
"""
import re
import subprocess
import sys
import time

NODE = re.compile(r"<node [^>]*>")


def adb(*args, text=True):
  return subprocess.run(["adb", *args], capture_output=True, text=text).stdout


def elements():
  # Android allows one UI automation connection at a time, so a dump can fail. Try again
  for _ in range(5):
    adb("shell", "uiautomator", "dump", "/sdcard/simplenews-ui.xml")
    xml = adb("exec-out", "cat", "/sdcard/simplenews-ui.xml")
    if "<hierarchy" in xml:
      break
    time.sleep(1)
  else:
    return
  for match in NODE.finditer(xml):
    node = match.group(0)

    def attribute(name):
      found = re.search(name + r'="([^"]*)"', node)
      return found.group(1) if found else ""

    bounds = [int(n) for n in re.findall(r"\d+", attribute("bounds"))]
    yield attribute("text"), attribute("content-desc"), bounds


def find(label):
  for text, description, bounds in elements():
    if label in (text, description) and len(bounds) == 4:
      return (bounds[0] + bounds[2]) // 2, (bounds[1] + bounds[3]) // 2
  return None


def main():
  command, label = sys.argv[1], sys.argv[2]
  if command == "wait":
    deadline = time.monotonic() + float(sys.argv[3] if len(sys.argv) > 3 else 30)
    while time.monotonic() < deadline:
      if find(label):
        return
      time.sleep(1)
    sys.exit(f"'{label}' didn't appear")
  if command == "tap":
    point = find(label)
    if not point:
      sys.exit(f"'{label}' isn't on the screen")
    adb("shell", "input", "tap", str(point[0]), str(point[1]))
    return
  sys.exit(f"unknown command {command}")


if __name__ == "__main__":
  main()
