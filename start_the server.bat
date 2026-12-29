@echo off
chcp 65001 >nul
title Nguyen Studio Server

echo.
echo   _   _                                ____  _             _ _
echo  ^| \ ^| ^| __ _ _   _ _   _  ___ _ __   / ___^|^| ^|_ _   _  __^| (_) ___
echo  ^|  \^| ^|/ _` ^| ^| ^| ^| ^| ^| ^|/ _ \ '_ \  \___ \^| __^| ^| ^| ^|/ _` ^| ^|/ _ \
echo  ^| ^|\  ^| (_^| ^| ^|_^| ^| ^|_^| ^|  __/ ^| ^| ^|  ___) ^| ^|_^| ^|_^| ^| (_^| ^| ^| (_) ^|
echo  ^|_^| \_^|\__, ^|\__,_^|\__, ^|\___^|_^| ^|_^| ^|____/ \__^|\__,_^|\__,_^|_^|\___/
echo         ^|___/       ^|___/
echo.
echo   ====================================================================
echo      [SERVER] Nguyen Studio SMP   ^|   [ENGINE] PaperMC   ^|   [MAX] 20
echo   ====================================================================
echo.
echo   ^> Starting server, please wait
echo.
pause

java -Xms6G -Xmx6G ^
-XX:+UseG1GC ^
-XX:+ParallelRefProcEnabled ^
-XX:MaxGCPauseMillis=200 ^
-XX:+UnlockExperimentalVMOptions ^
-XX:+DisableExplicitGC ^
-XX:+AlwaysPreTouch ^
-XX:G1NewSizePercent=30 ^
-XX:G1MaxNewSizePercent=40 ^
-XX:G1HeapRegionSize=8M ^
-XX:G1ReservePercent=20 ^
-XX:G1HeapWastePercent=5 ^
-XX:G1MixedGCCountTarget=4 ^
-XX:InitiatingHeapOccupancyPercent=15 ^
-XX:G1MixedGCLiveThresholdPercent=90 ^
-XX:G1RSetUpdatingPauseTimePercent=5 ^
-XX:SurvivorRatio=32 ^
-XX:+PerfDisableSharedMem ^
-XX:MaxTenuringThreshold=1 ^
-Dusing.aikars.flags=https://mcflags.emc.gs ^
-Daikars.new.flags=true ^
-jar server.jar nogui

pause