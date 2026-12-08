@echo off
rem ============================================================
rem  build.bat - ดับเบิลคลิกเพื่อ build ม็อด Kesshura บน Windows
rem  ต้องมี JDK 17 และไฟล์ Gradle wrapper (ดู INSTALL.md ข้อ A)
rem ============================================================
chcp 65001 >nul
setlocal
cd /d "%~dp0"

echo [1/3] ตรวจสอบ Java...
java -version 2>&1 | findstr /i "17\." >nul
if errorlevel 1 (
  echo.
  echo !! ไม่พบ Java 17 ใน PATH  กรุณาติดตั้ง JDK 17 ^(เช่น Eclipse Temurin 17^) แล้วลองใหม่
  echo    ดาวน์โหลด: https://adoptium.net/temurin/releases/?version=17
  pause
  exit /b 1
)

echo [2/3] ตรวจสอบ Gradle wrapper...
if not exist "gradlew.bat" (
  echo.
  echo !! ไม่พบ gradlew.bat
  echo    วิธีแก้: ดาวน์โหลด Forge MDK 1.20.1 ^(https://files.minecraftforge.net/net/minecraftforge/forge/index_1.20.1.html^)
  echo    แล้วคัดลอก 'gradlew', 'gradlew.bat' และโฟลเดอร์ 'gradle' ^(ที่มี wrapper/gradle-wrapper.jar^)
  echo    มาวางไว้ในโฟลเดอร์นี้  จากนั้นดับเบิลคลิก build.bat อีกครั้ง
  pause
  exit /b 1
)

echo [3/3] กำลัง build ^(ครั้งแรกใช้เวลานาน เพราะต้องโหลด Forge/Minecraft^)...
call gradlew.bat build --no-daemon
if errorlevel 1 (
  echo.
  echo !! build ล้มเหลว  ดูข้อความ error ด้านบน แล้วส่ง log มาให้ตรวจสอบ
  pause
  exit /b 1
)

echo.
echo ===== สำเร็จ =====
echo ไฟล์ม็อดอยู่ที่: %~dp0build\libs\kesshura-1.0.0.jar
echo ^(ใช้ไฟล์ที่ไม่มีคำว่า -sources หรือ -dev^)
echo นำไปวางใน %%appdata%%\.minecraft\mods พร้อม GeckoLib 4.4.9
pause
endlocal
