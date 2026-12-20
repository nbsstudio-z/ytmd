; YTMD 5.0. Interactive, per-user Unicode installer.
Unicode True
!include "MUI2.nsh"
!include "x64.nsh"
!include "LogicLib.nsh"
!include "FileFunc.nsh"
!include "Sections.nsh"
Name "YTMD 5.0"
BrandingText "NBS - No Bloat Software"
OutFile "${OUTPUT}"
RequestExecutionLevel user
InstallDir "$LOCALAPPDATA\Programs\YTMD"
SetCompressor /SOLID lzma
SetCompressorDictSize 32
SetDatablockOptimize on
ShowInstDetails nevershow
ShowUninstDetails nevershow
VIProductVersion "5.0.0.0"
VIAddVersionKey "ProductName" "YTMD"
VIAddVersionKey "ProductVersion" "5.0"
VIAddVersionKey "FileVersion" "5.0.0.0"
VIAddVersionKey "CompanyName" "NBS - No Bloat Software"
VIAddVersionKey "LegalCopyright" "NBS - No Bloat Software / GPL-3.0-or-later"
VIAddVersionKey "FileDescription" "YTMD Setup"
!define MUI_ICON "${ICONPATH}"
!define MUI_UNICON "${ICONPATH}"
!define MUI_ABORTWARNING
!define MUI_COMPONENTSPAGE_TEXT_TOP "$(Intro)"
!define MUI_COMPONENTSPAGE_NODESC
!insertmacro MUI_PAGE_COMPONENTS
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_RUN "$INSTDIR\YTMD.exe"
!define MUI_FINISHPAGE_RUN_TEXT "$(RunApp)"
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"
!insertmacro MUI_LANGUAGE "Russian"
LangString Intro ${LANG_ENGLISH} "Install YTMD for this account. Microsoft Setup will download WebView2 Runtime if needed. Terms and licenses are available on first launch."
LangString Intro ${LANG_RUSSIAN} "Установка YTMD для текущего пользователя. Если нет WebView2, установщик Microsoft скачает его. Условия и лицензии доступны при первом запуске."
LangString Shortcut ${LANG_ENGLISH} "Create a desktop shortcut"
LangString Shortcut ${LANG_RUSSIAN} "Создать ярлык на рабочем столе"
LangString RunApp ${LANG_ENGLISH} "Open YTMD"
LangString RunApp ${LANG_RUSSIAN} "Запустить YTMD"
LangString ExitApp ${LANG_ENGLISH} "Close YTMD and wait for downloads to finish before continuing."
LangString ExitApp ${LANG_RUSSIAN} "Закройте YTMD и дождитесь завершения загрузок."
LangString WebError ${LANG_ENGLISH} "Microsoft Edge WebView2 Runtime is required. Check your connection and run the installer again."
LangString WebError ${LANG_RUSSIAN} "Не удалось установить Microsoft Edge WebView2. Проверьте подключение и повторите установку."
!define UNKEY "Software\Microsoft\Windows\CurrentVersion\Uninstall\NBS.YTMD"
!define WVR "Software\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}"
!macro CheckActive
  FindWindow $0 "YTMD.NBS.5.Fixed"
  ${If} $0 != 0
    MessageBox MB_OK|MB_ICONEXCLAMATION "$(ExitApp)" /SD IDOK
    Abort
  ${EndIf}
  IfFileExists "$INSTDIR\runtime\pythonw.exe" 0 +7
    ClearErrors
    FileOpen $1 "$INSTDIR\runtime\pythonw.exe" a
    IfErrors 0 +3
    MessageBox MB_OK|MB_ICONEXCLAMATION "$(ExitApp)" /SD IDOK
    Abort
    FileClose $1
!macroend
Function .onInit
  ${IfNot} ${RunningX64}
    MessageBox MB_ICONSTOP "YTMD requires Windows x64." /SD IDOK
    Abort
  ${EndIf}
  SetShellVarContext current
  !insertmacro CheckActive
  ${GetParameters} $R0
  ClearErrors
  ${GetOptions} $R0 "/DESKTOP" $R1
  ${IfNot} ${Errors}
    !insertmacro SelectSection 1
  ${EndIf}
FunctionEnd
Function un.onInit
  SetShellVarContext current
  !insertmacro CheckActive
FunctionEnd
Function HasWebView
  SetRegView 32
  ReadRegStr $0 HKLM "${WVR}" "pv"
  ${If} $0 == ""
  ${OrIf} $0 == "0.0.0.0"
    ReadRegStr $0 HKCU "${WVR}" "pv"
  ${EndIf}
  SetRegView 64
FunctionEnd
Section "YTMD 5.0" App
  SectionIn RO
  Call HasWebView
  ${If} $0 == ""
  ${OrIf} $0 == "0.0.0.0"
    InitPluginsDir
    SetOutPath "$PLUGINSDIR"
    File "/oname=MicrosoftEdgeWebview2Setup.exe" "${BOOTSTRAP}"
    ExecWait '"$PLUGINSDIR\MicrosoftEdgeWebview2Setup.exe" /silent /install' $1
    Call HasWebView
    ${If} $0 == ""
    ${OrIf} $0 == "0.0.0.0"
      MessageBox MB_ICONSTOP "$(WebError)" /SD IDOK
      Abort
    ${EndIf}
  ${EndIf}
  SetOutPath "$INSTDIR"
  File /r "${PAYLOAD}\*.*"
  WriteUninstaller "$INSTDIR\Uninstall.exe"
  CreateShortcut "$SMPROGRAMS\YTMD.lnk" "$INSTDIR\YTMD.exe"
  WriteRegStr HKCU "${UNKEY}" "DisplayName" "YTMD"
  WriteRegStr HKCU "${UNKEY}" "DisplayVersion" "5.0"
  WriteRegStr HKCU "${UNKEY}" "DisplayIcon" "$INSTDIR\YTMD.exe"
  WriteRegStr HKCU "${UNKEY}" "Publisher" "NBS - No Bloat Software"
  WriteRegStr HKCU "${UNKEY}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${UNKEY}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegDWORD HKCU "${UNKEY}" "NoModify" 1
  WriteRegDWORD HKCU "${UNKEY}" "NoRepair" 1
SectionEnd
Section /o "$(Shortcut)" DesktopLink
  CreateShortcut "$DESKTOP\YTMD.lnk" "$INSTDIR\YTMD.exe"
  WriteRegDWORD HKCU "${UNKEY}" "DesktopLink" 1
SectionEnd
Section "Uninstall"
  SetRegView 64
  ReadRegDWORD $0 HKCU "${UNKEY}" "DesktopLink"
  ${If} $0 == 1
    Delete "$DESKTOP\YTMD.lnk"
  ${EndIf}
  Delete "$SMPROGRAMS\YTMD.lnk"
  !include "${CLEANUP}"
  Delete "$INSTDIR\Uninstall.exe"
  RMDir "$INSTDIR"
  DeleteRegKey HKCU "${UNKEY}"
SectionEnd
