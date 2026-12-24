@echo off
chcp 65001 >nul
title RIP_A - Rust PDF Studio
if not exist "target\release\rip_a.exe" cargo build --release
start "" "target\release\rip_a.exe"
