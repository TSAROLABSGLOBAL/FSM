#!/usr/bin/env bash
# Gradle 9.1+ and WFMBackend require JDK 25 for build and runtime.
export JAVA_HOME="/c/Program Files/Java/jdk-25.0.3"
export PATH=$JAVA_HOME/bin:$PATH
java -version