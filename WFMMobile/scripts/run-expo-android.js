#!/usr/bin/env node

const { existsSync, readdirSync } = require("fs");
const { join, delimiter } = require("path");
const { spawnSync } = require("child_process");

function listJdk17Folders(parent, prefix) {
  try {
    return readdirSync(parent, { withFileTypes: true })
      .filter((entry) => entry.isDirectory() && entry.name.toLowerCase().startsWith(prefix))
      .map((entry) => join(parent, entry.name));
  } catch {
    return [];
  }
}

const JDK_17_CANDIDATES = [
  process.env.JAVA17_HOME,
  process.env.JDK17_HOME,
  "C:\\Program Files\\Java\\jdk-17",
  "C:\\Program Files\\Eclipse Adoptium\\jdk-17",
  ...listJdk17Folders("C:\\Program Files\\Java", "jdk-17"),
  ...listJdk17Folders("C:\\Program Files\\Eclipse Adoptium", "jdk-17"),
  "C:\\Program Files\\Android\\Android Studio\\jbr",
].filter(Boolean);

function hasJava(candidate) {
  return existsSync(join(candidate, "bin", process.platform === "win32" ? "java.exe" : "java"));
}

function findJdk17() {
  return JDK_17_CANDIDATES.find(hasJava);
}

const jdk17 = findJdk17();

if (!jdk17) {
  console.error(
    "Could not find JDK 17. Install JDK 17 or set JAVA17_HOME/JDK17_HOME before running Android builds."
  );
  process.exit(1);
}

const expoCli = require.resolve("expo/bin/cli");
const env = {
  ...process.env,
  JAVA_HOME: jdk17,
  PATH: `${join(jdk17, "bin")}${delimiter}${process.env.PATH || ""}`,
};

console.log(`Using JAVA_HOME=${jdk17}`);

const result = spawnSync(
  process.execPath,
  [expoCli, "run:android", ...process.argv.slice(2)],
  {
    env,
    stdio: "inherit",
    shell: false,
  }
);

if (result.error) {
  console.error(result.error.message);
  process.exit(1);
}

process.exit(result.status ?? 1);
