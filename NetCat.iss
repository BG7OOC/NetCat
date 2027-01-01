#define Root AddBackslash(SourcePath)
#if !FileExists(Root + "package.bat")
  #error 请将 NetCat.iss 放在完整解压的工程中，与 package.bat 存放在同一目录。
#endif
#ifndef NetCatPrebuilt
  #if Exec(GetEnv("ComSpec"), "/D /C call package.bat auto > NetCat-build.log 2>&1 < NUL", SourcePath, 1) != 0
    #error Java 打包失败。请查看工程目录下的 NetCat-build.log，检查完整的 x64 JDK 21 或更高版本。
  #endif
#endif
#if !FileExists(Root + "dist\NetCat\NetCat.exe") || !FileExists(Root + "dist\NetCat\app\NetCat.jar") || !FileExists(Root + "dist\NetCat\runtime\bin\server\jvm.dll")
  #error 应用或运行时不完整，请检查 NetCat-build.log 并重新构建。
#endif
#define Ver "2.3.0"
[Setup]
AppId={{5B9EE14E-243E-4074-B1CF-B8B15CA34429}
AppName=NetCat
AppVersion={#Ver}
DefaultDirName={autopf}\NetCat
DisableProgramGroupPage=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
PrivilegesRequired=admin
ChangesEnvironment=yes
OutputDir=output
OutputBaseFilename=NetCat-Setup-{#Ver}-x64
WizardStyle=modern
Compression=lzma2
SolidCompression=yes
UninstallDisplayIcon={app}\NetCat.exe
VersionInfoVersion={#Ver}.0
ShowLanguageDialog=no
[Languages]
Name: "zh"; MessagesFile: "ChineseSimplified.isl"
[Tasks]
Name: "addpath"; Description: "将 NetCat 加入系统 PATH（可在终端运行 NetCat）"
Name: "desktop"; Description: "创建桌面快捷方式"; Flags: unchecked
[Files]
Source: "dist\NetCat\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
[Icons]
Name: "{autoprograms}\NetCat"; Filename: "{app}\NetCat.exe"; WorkingDir: "{app}"
Name: "{autodesktop}\NetCat"; Filename: "{app}\NetCat.exe"; WorkingDir: "{app}"; Tasks: desktop
[Run]
Filename: "{app}\NetCat.exe"; Description: "打开 NetCat"; Flags: nowait postinstall skipifsilent runasoriginaluser

[Code]
const
  EnvKey = 'SYSTEM\CurrentControlSet\Control\Session Manager\Environment';
  OwnerKey = 'Software\NetCatDesktop\Setup';

function NormalDir(S: String): String;
begin
  S := Trim(S);
  if (Length(S) > 1) then
    if (S[1] = '"') and (S[Length(S)] = '"') then
      S := Copy(S, 2, Length(S)-2);
  Result := Lowercase(RemoveBackslashUnlessRoot(S));
end;

function LocateEntry(Value, Folder: String; var StartAt, Count: Integer): Boolean;
var
  I: Integer;
  Part: String;
begin
  Result := False;
  StartAt := 1;
  Value := Value + ';';
  for I := 1 to Length(Value) do
    if Value[I] = ';' then begin
      Count := I - StartAt;
      Part := Copy(Value, StartAt, Count);
      if NormalDir(Part) = NormalDir(Folder) then begin
        Result := True;
        Exit;
      end;
      StartAt := I + 1;
    end;
end;

procedure RemoveOwnedPath;
var
  Folder, Value: String;
  Offset, Size: Integer;
begin
  if not RegQueryStringValue(HKLM64, OwnerKey, 'AddedFolder', Folder) then Exit;
  if NormalDir(Folder) <> NormalDir(ExpandConstant('{app}')) then Exit;
  if not RegQueryStringValue(HKLM64, EnvKey, 'Path', Value) then Exit;
  if LocateEntry(Value, Folder, Offset, Size) then begin
    if Offset > 1 then Delete(Value, Offset-1, Size+1)
    else Delete(Value, Offset, Size+1);
    if not RegWriteExpandStringValue(HKLM64, EnvKey, 'Path', Value) then begin
      Log('NetCat: PATH cleanup failed');
      Exit;
    end;
  end;
  RegDeleteValue(HKLM64, OwnerKey, 'AddedFolder');
  RegDeleteKeyIfEmpty(HKLM64, OwnerKey);
end;

function AddNetCatPath: Boolean;
var
  Folder, Value: String;
  Offset, Size: Integer;
begin
  Result := False;
  Folder := ExpandConstant('{app}');
  if (Pos(';', Folder) > 0) or (Pos('%', Folder) > 0) then Exit;
  if not FileExists(ExpandConstant('{app}\NetCat.exe')) then Exit;
  if not RegQueryStringValue(HKLM64, EnvKey, 'Path', Value) then Exit;
  if LocateEntry(Value, Folder, Offset, Size) then begin
    Result := True;
    Exit;
  end;
  if Value <> '' then Value := Value + ';';
  Value := Value + Folder;
  if Length(Value) >= 32767 then Exit;
  if not RegWriteStringValue(HKLM64, OwnerKey, 'AddedFolder', Folder) then Exit;
  Result := RegWriteExpandStringValue(HKLM64, EnvKey, 'Path', Value);
  if not Result then RegDeleteValue(HKLM64, OwnerKey, 'AddedFolder');
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep <> ssPostInstall then Exit;
  if WizardIsTaskSelected('addpath') then begin
    if not AddNetCatPath then
      SuppressibleMsgBox('NetCat 已安装，但未能加入系统 PATH。仍可从开始菜单启动。', mbInformation, MB_OK, IDOK);
  end else RemoveOwnedPath;
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
begin
  if CurUninstallStep = usUninstall then RemoveOwnedPath;
end;
