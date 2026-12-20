/* YTMD 5.0 launcher. GPL-3.0-or-later. Start only the fixed, adjacent runtime. */
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <wchar.h>

static int problem(void) {
    MessageBoxW(NULL, L"Could not open YTMD. Reinstall YTMD.",
        L"YTMD", MB_OK | MB_ICONERROR);
    return 1;
}

int WINAPI wWinMain(HINSTANCE current,HINSTANCE previous,PWSTR command,int show) {
    (void) current; (void) previous; (void) command; (void) show;
    static WCHAR directory[32768],python[32768],program[32768];
    const DWORD n=GetModuleFileNameW(NULL,directory,ARRAYSIZE(directory));
    if (!n || n>=ARRAYSIZE(directory)-64) return problem();
    WCHAR *name=wcsrchr(directory,L'\\');
    if (!name) return problem();
    wcscpy(name+1,L"runtime");
    wcscpy(python,directory); wcscat(python,L"\\pythonw.exe");
    wcscpy(program,directory); wcscat(program,L"\\desktop.py");
    if (GetFileAttributesW(program)==INVALID_FILE_ATTRIBUTES) return problem();
    WCHAR line[]=L"pythonw.exe -B -X utf8 desktop.py";
    STARTUPINFOW startup={0};
    PROCESS_INFORMATION process={0};
    startup.cb=sizeof(startup);
    if (!CreateProcessW(python,line,NULL,NULL,FALSE,0,NULL,directory,&startup,&process))
        return problem();
    CloseHandle(process.hThread);
    CloseHandle(process.hProcess);
    return 0;
}
