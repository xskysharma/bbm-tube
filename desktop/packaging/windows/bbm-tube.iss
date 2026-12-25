; One installer for every Windows PC: it holds the app for Intel and AMD (x64) and for
; Qualcomm Snapdragon (ARM64), and puts the right one in place.
; ISCC /DVersion=1.0.9 /DX64=folder /DArm64=folder /O<out> bbm-tube.iss
[Setup]
AppId={{6A8C5D0E-1E0B-4B8F-9E6C-BB7B1006F1A4}
AppName=BBM-Tube
AppVersion={#Version}
AppVerName=BBM-Tube {#Version}
AppPublisher=xskysharma
AppPublisherURL=https://github.com/xskysharma/bbm-tube
AppSupportURL=https://github.com/xskysharma/bbm-tube/issues
VersionInfoVersion={#Version}
DefaultDirName={autopf}\BBM-Tube
DefaultGroupName=BBM-Tube
DisableProgramGroupPage=yes
DisableDirPage=auto
; No administrator needed: it installs for the person who runs it.
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
MinVersion=10.0.17763
ArchitecturesAllowed=x64compatible or arm64
ArchitecturesInstallIn64BitMode=x64compatible or arm64
Uninstallable=not IsPortableUpdate
CreateUninstallRegKey=not IsPortableUpdate
UninstallDisplayIcon={app}\bbm-tube.exe
UninstallDisplayName=BBM-Tube
SetupIconFile=..\..\assets\bbm-tube.ico
WizardStyle=modern
WizardSmallImageFile=small.bmp
Compression=lzma2/ultra64
SolidCompression=yes
CloseApplications=yes
RestartApplications=yes
OutputBaseFilename=BBM-Tube-Setup-{#Version}
LicenseFile=..\..\LICENSE

[Tasks]
Name: desktopicon; Description: "Put BBM-Tube on the desktop"; Check: not IsPortableUpdate

[Files]
Source: "{#Arm64}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs; Check: IsArm64
Source: "{#X64}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs solidbreak; Check: not IsArm64

[InstallDelete]
; an installed copy is not a portable one
Type: files; Name: "{app}\bbm-tube.portable"; Check: not IsPortableUpdate

[Icons]
Name: "{autoprograms}\BBM-Tube"; Filename: "{app}\bbm-tube.exe"; Check: not IsPortableUpdate
Name: "{autodesktop}\BBM-Tube"; Filename: "{app}\bbm-tube.exe"; Tasks: desktopicon

[Registry]
Root: HKA; Subkey: "Software\Classes\bbm-tube"; ValueType: string; ValueData: "URL:BBM-Tube"; Flags: uninsdeletekey; Check: not IsPortableUpdate
Root: HKA; Subkey: "Software\Classes\bbm-tube"; ValueType: string; ValueName: "URL Protocol"; ValueData: ""; Check: not IsPortableUpdate
Root: HKA; Subkey: "Software\Classes\bbm-tube\DefaultIcon"; ValueType: string; ValueData: "{app}\bbm-tube.exe,0"; Check: not IsPortableUpdate
Root: HKA; Subkey: "Software\Classes\bbm-tube\shell\open\command"; ValueType: string; ValueData: """{app}\bbm-tube.exe"" ""%1"""; Check: not IsPortableUpdate
; the app writes this one itself, for its notifications
Root: HKA; Subkey: "Software\Classes\AppUserModelId\BBMTube.Desktop"; ValueType: none; Flags: dontcreatekey uninsdeletekey; Check: not IsPortableUpdate

[Run]
Filename: "{app}\bbm-tube.exe"; Description: "Open BBM-Tube"; Flags: nowait postinstall skipifsilent
; an update from inside the app opens it again
Filename: "{app}\bbm-tube.exe"; Flags: nowait; Check: ReopenAfterUpdate

[Code]
function IsPortableUpdate: Boolean;
begin
  Result := ExpandConstant('{param:PORTABLEUPDATE|0}') = '1';
end;

function ReopenAfterUpdate: Boolean;
begin
  Result := WizardSilent and (ExpandConstant('{param:NOREOPEN|0}') <> '1');
end;
