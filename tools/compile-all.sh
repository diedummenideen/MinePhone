#!/bin/bash
# usage: tools/compile-all.sh <gradle task> <mc version>...   (task = compileJava | build)
export JAVA_HOME="${JAVA_HOME:-C:/Users/rpohl/.gradle/jdks/jdk-25.0.5.1+2}"  # override in CI / on other machines
task=$1; shift
for v in "$@"; do
  case $v in
    1.21|1.21.1) era=a;; 1.21.2|1.21.3|1.21.4) era=b;; 1.21.5) era=c;; 1.21.6|1.21.7|1.21.8) era=d;;
    1.21.9|1.21.10) era=e;; 1.21.11) era=f;; 26.3) era=h;; 26.2) era=i;; *) era=g;;
  esac
  case $v in 1.21|1.21.1|1.21.2|1.21.3|1.21.4) m=mcef;; *) m=nomcef;; esac
  extra=""; case $era in c|d|e|f|g|h|i) extra=phone2d;; esac
  python tools/genport.py $v era/$era $m $extra >/dev/null
  ./gradlew -p ports/$v $task --no-daemon -q > ports/$v/out.log 2>&1 && echo "$v OK" || echo "$v FAIL"
done
echo ALLDONE
