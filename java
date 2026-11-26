# **Upgrade OpenJDK for Azure Self-Hosted Integration Runtime (SHIR)**

Based on your screenshot, your Azure Windows Server is currently running **AdoptOpenJDK 8 Update 265 (64-bit)**:

```
openjdk version "1.8.0_265"
OpenJDK Runtime Environment (AdoptOpenJDK)
OpenJDK 64-Bit Server VM
```

This is an outdated Java release from 2020 and should be replaced with a current, security-patched version.

Since you are running **Windows Server Core 2022**, the procedure below uses PowerShell and silent MSI installation. You do not need a graphical desktop or Control Panel.

## **1. Recommended OpenJDK version for SHIR**

Microsoft's current self-hosted integration runtime documentation recommends Java 11 from providers such as Microsoft OpenJDK or Eclipse Temurin. Its troubleshooting documentation also specifies Java 11 or greater.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://learn.microsoft.com\&sz=32)

Microsoft Learn+1



As of **25 November 2026**, the following are the latest available security-patched releases in the Java 11 branch:

| Component               | Version                     |
| ----------------------- | --------------------------- |
| Currently installed     | AdoptOpenJDK 8u265          |
| Recommended replacement | Microsoft Build of OpenJDK  |
| Recommended version     | **11.0.33.1 LTS**           |
| Alternative             | Eclipse Temurin 11.0.33.1+1 |
| Architecture            | Windows x64 (64-bit)        |
| Package type            | JDK MSI                     |
| Operating system        | Windows Server Core 2022    |
| Java usage              | SHIR Parquet processing     |

Microsoft has published its November 2026 critical patch update, which includes OpenJDK 11.0.33.1.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://learn.microsoft.com\&sz=32)

Microsoft Learn+2



**I recommend Microsoft Build of OpenJDK 11.0.33.1 LTS** for your Azure VM. Although newer Java major versions exist, Java 11 is explicitly named in Microsoft's SHIR setup guidance. This makes it a conservative choice for an existing production integration runtime.

Official download pages:

- [Microsoft Build of OpenJDK](https://learn.microsoft.com/en-us/java/openjdk/download?utm_source=chatgpt.com)
- [Eclipse Temurin releases](https://adoptium.net/temurin/releases/?version=11\&utm_source=chatgpt.com)
- [Microsoft SHIR installation and prerequisites](https://learn.microsoft.com/en-us/azure/data-factory/create-self-hosted-integration-runtime?utm_source=chatgpt.com)

## **2. Recommended upgrade approach**

Do not uninstall the existing OpenJDK before installing and preparing its replacement.

1

Check existing Java and SHIR configuration

2

Back up configuration and prepare VM recovery

3

Download and verify the new OpenJDK installer

4

Drain SHIR workloads and stop the service

5

Install OpenJDK 11 LTS

6

Configure JAVA_HOME and system PATH

7

Restart and validate Parquet processing

8

Uninstall vulnerable AdoptOpenJDK 8

9

Reboot, validate and rescan vulnerabilities

If your SHIR has only one node, stopping its service or rebooting the VM will cause temporary downtime. If you have a highly available multi-node SHIR, upgrade one node at a time and validate it before proceeding to the next node.

## **3. Check the existing Java and SHIR configuration**

Log in to your Azure Windows Server Core VM and open **PowerShell as Administrator**.

Run the following commands individually.

### **Check the current Java version and location**

```
java -version

where.exe java

Get-Command java -All | Select-Object Source
```

Check the Java installation directory:

```
java -XshowSettings:properties -version 2>&1 |
    Select-String "java.home|java.vendor|java.version"
```

### **Check the JAVA_HOME environment variable**

```
[Environment]::GetEnvironmentVariable("JAVA_HOME","Machine")
```

Also check whether a user-level variable is configured:

```
[Environment]::GetEnvironmentVariable("JAVA_HOME","User")
```

### **Check the system PATH**

```
[Environment]::GetEnvironmentVariable("Path","Machine") -split ";"
```

### **Check the SHIR service**

```
Get-Service -Name DIAHostService
```

Expected output:

```
Status   Name             DisplayName
------   ----             -----------
Running  DIAHostService   Integration Runtime Service
```

Check the service account:

```
Get-CimInstance Win32_Service -Filter "Name='DIAHostService'" |
    Select-Object Name, State, StartName, PathName
```

The default service account is `NT SERVICE\DIAHostService`.

### **Identify installed Java software**

Run the following to retrieve installed Java packages and their uninstall information:

```
$RegPaths = @(
    "HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\*"
    "HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\*"
)

Get-ItemProperty -Path $RegPaths -ErrorAction SilentlyContinue |
    Where-Object {
        $_.DisplayName -match "Java|OpenJDK|AdoptOpenJDK|Temurin"
    } |
    Select-Object DisplayName, DisplayVersion, InstallLocation,
        UninstallString, PSChildName |
    Format-List
```

Save the old installation location and product GUID. You will need them when uninstalling Java 8.

Avoid using `Win32_Product` or `wmic product` for software inventory because these can trigger Windows Installer consistency checks.

## **4. Back up the existing configuration**

Before making changes, I recommend creating an Azure VM restore point or an appropriate Azure Backup recovery point.

Create a local working directory for installation files and configuration backups.

```
New-Item -Path "C:\JavaUpgrade" -ItemType Directory -Force
```

Back up the machine environment variables:

```
reg.exe export `
"HKLM\SYSTEM\CurrentControlSet\Control\Session Manager\Environment" `
"C:\JavaUpgrade\Environment-Backup.reg" /y
```

Back up the Java registry configuration if it exists:

```
if (Test-Path "HKLM:\SOFTWARE\JavaSoft") {
    reg.exe export "HKLM\SOFTWARE\JavaSoft" `
        "C:\JavaUpgrade\JavaSoft-Backup.reg" /y
}
```

Save the existing JAVA_HOME and PATH values separately:

```
[Environment]::GetEnvironmentVariable("JAVA_HOME","Machine") |
    Set-Content "C:\JavaUpgrade\Old-JAVA_HOME.txt"

[Environment]::GetEnvironmentVariable("Path","Machine") |
    Set-Content "C:\JavaUpgrade\Old-PATH.txt"
```

If other applications on this server depend on Java 8, confirm that they support Java 11 before removing the old installation.

## **5. Download the latest Microsoft OpenJDK 11 installer**

**Microsoft OpenJDK 11.0.33.1 LTS**

Windows x64 · MSI installer · November 2026 security release

[Download MSI directly](https://aka.ms/download-jdk/microsoft-jdk-11.0.33.1-windows-x64.msi?utm_source=chatgpt.com)

Alternatively, download directly from PowerShell on your Server Core VM.

```
$DownloadURL = "https://aka.ms/download-jdk/microsoft-jdk-11.0.33.1-windows-x64.msi"

$Installer = "C:\JavaUpgrade\microsoft-jdk-11.0.33.1-windows-x64.msi"

Invoke-WebRequest -Uri $DownloadURL `
    -OutFile $Installer -UseBasicParsing
```

If your VM does not have outbound internet access, download the installer on an approved workstation and transfer it to the VM.

Microsoft also provides a permanent URL that points to the latest Java 11 release:

```
https://aka.ms/download-jdk/microsoft-jdk-11-windows-x64.msi
```

For production change management, I prefer the version-specific URL so that the exact software version is recorded.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://learn.microsoft.com\&sz=32)

Microsoft Learn+1



### **Verify the digital signature**

```
Get-AuthenticodeSignature -FilePath $Installer |
    Format-List Status, StatusMessage, SignerCertificate
```

The signature should be valid and the signer should be Microsoft.

### **Verify the SHA256 checksum**

```
Get-FileHash -Path $Installer -Algorithm SHA256
```

Compare the output with Microsoft's published checksum:

[Official SHA256 checksum](https://aka.ms/download-jdk/microsoft-jdk-11.0.33.1-windows-x64.msi.sha256sum.txt?utm_source=chatgpt.com)

Do not proceed if the signature is invalid or the checksum does not match.

## **6. Stop the Self-Hosted Integration Runtime service**

Before stopping the service, log in to Azure Data Factory Studio or Synapse Studio.

Navigate to:

**Monitor → Pipeline runs**

Ensure no pipelines using this SHIR node are actively running. Prevent new workloads from starting during the maintenance window.

Once it is safe to stop the service:

```
Stop-Service -Name DIAHostService

Get-Service -Name DIAHostService
```

Expected result:

```
Status   Name
------   ----
Stopped  DIAHostService
```

You do not need to uninstall, unregister or recreate the integration runtime itself.

## **7. Install Microsoft OpenJDK 11 silently**

Execute the following PowerShell commands:

```
$Installer = "C:\JavaUpgrade\microsoft-jdk-11.0.33.1-windows-x64.msi"

$InstallDir = "C:\Program Files\Microsoft\jdk-11.0.33.1"

$Arguments = @(
    "/i"
    "`"$Installer`""
    "ADDLOCAL=FeatureMain"
    "INSTALLDIR=`"$InstallDir`""
    "ALLUSERS=1"
    "/qn"
    "/norestart"
    "/L*v"
    "C:\JavaUpgrade\Java11-Install.log"
)

$Result = Start-Process -FilePath "msiexec.exe" `
    -ArgumentList $Arguments -Wait -PassThru

$Result.ExitCode
```

This installs the JDK without requiring a graphical interface. We will configure the environment variables manually to control which Java installation SHIR uses.

Microsoft officially documents the silent MSI installation method and its installation features.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://learn.microsoft.com\&sz=32)

Microsoft Learn



### **Interpret the installation exit code**

| Exit code | Meaning                                  |
| --------- | ---------------------------------------- |
| 0         | Installation successful                  |
| 3010      | Installation successful; reboot required |
| 1641      | Installer initiated a restart            |
| 1603      | Fatal installation error                 |
| 1618      | Another installation is in progress      |
| 1619      | Installer package could not be opened    |

If the installation fails, review the log:

```
Get-Content "C:\JavaUpgrade\Java11-Install.log" -Tail 100
```

Do not remove Java 8 if the new Java installation has failed.

### **Confirm the installation directory**

```
Get-ChildItem "C:\Program Files\Microsoft" -Directory |
    Where-Object { $_.Name -like "jdk*" }
```

Confirm Java 11 is installed:

```
& "$InstallDir\bin\java.exe" -version
```

If the MSI created a differently named installation folder, update `$InstallDir` to the actual JDK root directory before proceeding.

Expected version:

```
openjdk version "11.0.33.1"
OpenJDK Runtime Environment Microsoft-...
OpenJDK 64-Bit Server VM Microsoft-...
```

## **8. Configure JAVA_HOME and system PATH**

This is one of the most important steps for SHIR.

Microsoft documents that SHIR checks the legacy Java runtime registry configuration first and then uses the system-level `JAVA_HOME` variable for OpenJDK.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://learn.microsoft.com\&sz=32)

Microsoft Learn



**Azure Self-Hosted Integration Runtime**

DIAHostService

**1. Check legacy Java registry**

JavaSoft → Java Runtime Environment

If not found

**2. Check system JAVA_HOME**

C:\Program Files\Microsoft\jdk-11.0.33.1

**Java Virtual Machine**

bin\server\jvm.dll

**Parquet serialization and deserialization**

### **Set the machine-level JAVA_HOME**

```
$JavaHome = "C:\Program Files\Microsoft\jdk-11.0.33.1"

if (!(Test-Path "$JavaHome\bin\java.exe")) {
    throw "Java installation directory is incorrect."
}

[Environment]::SetEnvironmentVariable(
    "JAVA_HOME",
    $JavaHome,
    "Machine"
)
```

The JAVA_HOME value must point to the **JDK root directory**, not to the `bin` folder or the Java executable.

### **Add Java 11 to the system PATH**

The following preserves existing PATH entries and places the new Java executable directory first.

```
$EnvKey = "HKLM:\SYSTEM\CurrentControlSet\Control\Session Manager\Environment"

$CurrentPath = (Get-Item $EnvKey).GetValue(
    "Path",
    "",
    [Microsoft.Win32.RegistryValueOptions]::DoNotExpandEnvironmentNames
)

$NewPath = (@("$JavaHome\bin") + @(
    $CurrentPath -split ";" |
        Where-Object {
            $_ -and $_ -ne "$JavaHome\bin"
        }
)) -join ";"

Set-ItemProperty -Path $EnvKey -Name Path `
    -Value $NewPath -Type ExpandString
```

Refresh the current PowerShell session:

```
$env:JAVA_HOME = $JavaHome

$env:Path = "$JavaHome\bin;" + $env:Path
```

### **Verify the configuration**

```
java -version

where.exe java

$env:JAVA_HOME

Test-Path "$env:JAVA_HOME\bin\java.exe"

Test-Path "$env:JAVA_HOME\bin\server\jvm.dll"
```

Both `Test-Path` commands should return:

```
True
```

## **9. Check for old Java registry entries**

Even if `java -version` shows Java 11, SHIR could still use Java 8 because of the legacy registry configuration.

Run:

```
reg.exe query "HKLM\SOFTWARE\JavaSoft\Java Runtime Environment" /s
```

Also inspect other Java registry entries:

```
reg.exe query "HKLM\SOFTWARE\AdoptOpenJDK" /s

reg.exe query "HKLM\SOFTWARE\JavaSoft" /s
```

A possible old configuration might look like:

```
CurrentVersion    REG_SZ    1.8

JavaHome          REG_SZ    C:\Program Files\AdoptOpenJDK\...
```

The exact values depend on your original installation.

**Important:** If the legacy JavaSoft runtime registry points to Java 8, a successful Parquet test at this stage may still be using Java 8.

In that situation, after verifying that Java 11 is correctly installed and you have a recovery point, proceed to uninstall the old Java in step 11 before conducting the final SHIR test. Do not indiscriminately delete Java registry keys.

## **10. Restart SHIR and perform initial testing**

If there is no legacy registry configuration overriding Java 11, restart the integration runtime service:

```
Start-Service -Name DIAHostService

Get-Service -Name DIAHostService
```

A VM reboot is recommended to ensure Windows services inherit the updated machine environment variables.

When approved within your maintenance window:

```
Restart-Computer
```

After reconnecting, open Azure Data Factory Studio.

Navigate to:

**Manage → Integration runtimes → Your Self-Hosted IR → Nodes**

Confirm that your node is online.

Next, test an actual pipeline using Parquet processing, preferably:

- SQL Server to Parquet in Azure Data Lake Storage.
- Parquet in Azure Blob Storage to SQL Server.
- CSV to Parquet conversion.
- Parquet to CSV conversion.

Use your existing SHIR as the integration runtime.

A simple binary file copy or linked service connection test is not sufficient because it might not invoke the Java runtime used for Parquet processing.

## **11. Uninstall vulnerable AdoptOpenJDK 8u265**

After installing the replacement and confirming that it is ready, remove the old Java software.

### **Step 11.1 — Stop SHIR again**

Make sure no jobs are running.

```
Stop-Service -Name DIAHostService
```

### **Step 11.2 — Identify the old Java product GUID**

```
$RegPaths = @(
    "HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\*"
    "HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\*"
)

$OldJava = Get-ItemProperty -Path $RegPaths `
    -ErrorAction SilentlyContinue |
    Where-Object {
        $_.DisplayName -match "AdoptOpenJDK" -and
        (
            $_.DisplayVersion -match "265" -or
            $_.DisplayName -match "265"
        )
    }

$OldJava |
    Select-Object DisplayName, DisplayVersion,
        InstallLocation, PSChildName, UninstallString |
    Format-List
```

You should see the old AdoptOpenJDK package and its uninstall information.

For an MSI installation, `PSChildName` will usually contain a GUID enclosed in curly brackets.

### **Step 11.3 — Perform silent uninstallation**

If the previous command identifies exactly one MSI package matching the vulnerable Java version, run:

```
if (
    @($OldJava).Count -eq 1 -and
    $OldJava.PSChildName -match '^\{[0-9A-Fa-f-]{36}\}$'
) {
    $ProductCode = $OldJava.PSChildName

    $Result = Start-Process -FilePath "msiexec.exe" `
        -ArgumentList "/x $ProductCode /qn /norestart /L*v C:\JavaUpgrade\Java8-Uninstall.log" `
        -Wait -PassThru

    $Result.ExitCode
}
else {
    Write-Warning "Identify the exact old Java package manually."
}
```

Expected result is `0` or `3010`.

This command deliberately targets the old AdoptOpenJDK 8u265 installation instead of uninstalling all Java packages on the server.

If no MSI package is returned, the original Java may have been installed using a ZIP archive or another installer. Review the original `java.home` location and uninstall information before removing its files.

## **12. Remove residual vulnerable Java files**

Uninstalling software does not always remove every file that vulnerability scanners detect.

Check the following common locations:

```
$JavaFolders = @(
    "C:\Program Files\AdoptOpenJDK"
    "C:\Program Files\Eclipse Adoptium"
    "C:\Program Files\Java"
    "C:\Program Files (x86)\Java"
    "C:\Program Files (x86)\AdoptOpenJDK"
    "C:\Program Files\Microsoft"
)

foreach ($Folder in $JavaFolders) {
    if (Test-Path $Folder) {
        Get-ChildItem -Path $Folder -Directory
    }
}
```

Search these directories for remaining Java executables and JVM libraries:

```
foreach ($Folder in $JavaFolders) {
    if (Test-Path $Folder) {
        Get-ChildItem -Path $Folder -Recurse -File `
            -ErrorAction SilentlyContinue |
            Where-Object {
                $_.Name -in @("java.exe","javaw.exe","jvm.dll")
            } |
            Select-Object FullName,
                @{Name="Version";Expression={$_.VersionInfo.ProductVersion}}
    }
}
```

If you find a confirmed residual Java 8u265 installation directory that is no longer used, remove that specific directory.

For example, if the old folder is:

```
C:\Program Files\AdoptOpenJDK\jdk-8.0.265.01-hotspot
```

Preview the deletion:

```
Remove-Item `
    -LiteralPath "C:\Program Files\AdoptOpenJDK\jdk-8.0.265.01-hotspot" `
    -Recurse -Force -WhatIf
```

After verifying that the directory is correct:

```
Remove-Item `
    -LiteralPath "C:\Program Files\AdoptOpenJDK\jdk-8.0.265.01-hotspot" `
    -Recurse -Force
```

The folder above is an example. Use the actual old installation path identified on your server.

Do not delete the entire Microsoft, Java or AdoptOpenJDK parent directory without checking its contents.

## **13. Clean up old PATH and registry references**

### **Check the system PATH**

```
[Environment]::GetEnvironmentVariable("Path","Machine") -split ";"
```

Look for obsolete entries pointing to the removed Java 8 installation.

To remove a specific old PATH entry:

```
$OldBin = "C:\Program Files\AdoptOpenJDK\jdk-8.0.265.01-hotspot\bin"

$EnvKey = "HKLM:\SYSTEM\CurrentControlSet\Control\Session Manager\Environment"

$CurrentPath = (Get-Item $EnvKey).GetValue(
    "Path",
    "",
    [Microsoft.Win32.RegistryValueOptions]::DoNotExpandEnvironmentNames
)

$CleanPath = ($CurrentPath -split ";" |
    Where-Object {
        $_ -and $_.TrimEnd("\") -ne $OldBin.TrimEnd("\")
    }) -join ";"

Set-ItemProperty -Path $EnvKey -Name Path `
    -Value $CleanPath -Type ExpandString
```

Replace `$OldBin` with the exact obsolete PATH entry from your server. Repeat for any other confirmed obsolete Java 8 entries.

### **Reconfirm JAVA_HOME after uninstalling Java 8**

The old MSI installer may modify environment variables during uninstallation.

```
[Environment]::SetEnvironmentVariable(
    "JAVA_HOME",
    $JavaHome,
    "Machine"
)
```

Re-run the PATH configuration from step 8 if necessary.

### **Recheck the legacy Java registry**

```
reg.exe query "HKLM\SOFTWARE\JavaSoft\Java Runtime Environment" /s
```

If it still references the removed Java 8 directory, investigate and clean up the specific stale registry entries after confirming no other Java application uses them.

Do not delete the complete `HKLM\SOFTWARE\JavaSoft` registry tree.

Also check for obsolete Java 8 references in any user-specific environment variables or application configurations.

## **14. Reboot the Azure Windows Server**

Once the installation, uninstallation and cleanup are complete, reboot the VM during the approved maintenance window.

```
Restart-Computer -Force
```

This ensures that SHIR and its worker processes start with the new environment configuration.

## **15. Post-upgrade validation**

After reconnecting to the VM, execute:

```
Write-Host "=== Java Version ==="
java -version

Write-Host "=== Java Executable Location ==="
where.exe java

Write-Host "=== JAVA_HOME ==="
[Environment]::GetEnvironmentVariable("JAVA_HOME","Machine")

Write-Host "=== JVM DLL ==="
Test-Path "$env:JAVA_HOME\bin\server\jvm.dll"

Write-Host "=== SHIR Service ==="
Get-Service -Name DIAHostService

Write-Host "=== Installed Java Software ==="
Get-ItemProperty -Path $RegPaths -ErrorAction SilentlyContinue |
    Where-Object {
        $_.DisplayName -match "Java|OpenJDK|AdoptOpenJDK|Temurin"
    } |
    Select-Object DisplayName, DisplayVersion
```

If this is a new PowerShell session, redefine `$RegPaths` using the registry paths from step 11.

Your expected final configuration should look like this:

| Validation                   | Expected result        |
| ---------------------------- | ---------------------- |
| Java version                 | 11.0.33.1              |
| Java architecture            | 64-bit                 |
| Java vendor                  | Microsoft              |
| JAVA_HOME                    | New JDK root directory |
| jvm.dll exists               | True                   |
| SHIR service                 | Running                |
| SHIR node in Azure           | Online                 |
| Java 8u265 package           | Not installed          |
| Java 8u265 residual binaries | Not present            |
| Parquet read/write pipeline  | Successful             |

### **Verify which JVM SHIR actually loads**

During a Parquet processing test, you can attempt to identify running processes that have loaded `jvm.dll`.

```
Get-Process | ForEach-Object {
    $Process = $_

    try {
        $Process.Modules |
            Where-Object { $_.ModuleName -eq "jvm.dll" } |
            Select-Object `
                @{Name="Process";Expression={$Process.ProcessName}},
                FileName
    }
    catch {}
}
```

If the SHIR worker process appears, its JVM path should reference the new Microsoft JDK directory. This is stronger evidence than checking `java -version` alone.

The command may not return a result if the worker process has already exited or its modules cannot be inspected.

## **16. Check SHIR event logs if Parquet processing fails**

List the integration runtime event logs:

```
Get-WinEvent -ListLog "*Integration*"
```

Review recent application errors:

```
Get-WinEvent -FilterHashtable @{
    LogName = "Application"
    StartTime = (Get-Date).AddHours(-2)
    Level = 2
} -MaxEvents 30 -ErrorAction SilentlyContinue |
    Select-Object TimeCreated, ProviderName, Message |
    Format-List
```

Common troubleshooting scenarios:

| Error                     | Possible cause                                    |
| ------------------------- | ------------------------------------------------- |
| `UserErrorJreNotFound`    | Incorrect JAVA_HOME or stale registry             |
| `JreNotFound`             | Java runtime could not be located                 |
| `jvm.dll not found`       | Incorrect installation path or missing dependency |
| `BadImageFormatException` | Architecture mismatch                             |
| `Access denied`           | Service account lacks access to JDK files         |
| `Java heap space`         | Insufficient Java heap memory                     |
| SHIR node offline         | Service startup or connectivity issue             |

Refer to Microsoft's [SHIR troubleshooting guide](https://learn.microsoft.com/en-us/azure/data-factory/self-hosted-integration-runtime-troubleshoot-guide?utm_source=chatgpt.com) for additional information.

## **17. Rollback plan**

If Parquet pipelines fail following the upgrade, do not continue processing production workloads until the problem is resolved.

If Java 8 has not yet been removed, you can temporarily restore the previous Java environment configuration using the backup taken in step 4 and reboot the VM.

If Java 8 has already been removed, use the approved VM recovery point or recovery procedure if necessary.

Restoring Java 8u265 should be treated as a temporary emergency rollback because it reintroduces the vulnerability.

## **18. Vulnerability remediation checklist**

You can use this checklist for your change implementation and security remediation tracking.

## **Implementation progress**

0 / 16

Azure VM backup or restore point created

Existing Java installation and product GUID recorded

JAVA_HOME, PATH and registry backed up

New Microsoft OpenJDK installer downloaded and verified

SHIR workloads drained

Microsoft OpenJDK 11.0.33.1 installed

Machine-level JAVA_HOME configured

System PATH updated

AdoptOpenJDK 8u265 uninstalled

Residual vulnerable Java binaries removed

Obsolete PATH and registry entries reviewed

Azure VM rebooted

SHIR service confirmed running

SHIR node confirmed online in Azure

Parquet read/write pipelines tested successfully

Vulnerability scan completed and finding reviewed

&#x20;Copy remediation checklist

## **19. Can you use Java 17, 21 or 25 instead?**

| Java LTS version | Latest Microsoft release | Earliest Microsoft end of support |
| ---------------- | ------------------------ | --------------------------------- |
| Java 11          | 11.0.33.1                | September 2027                    |
| Java 17          | 17.0.21.1                | September 2027                    |
| Java 21          | 21.0.13.1                | September 2028                    |
| Java 25          | 25.0.5.1                 | September 2030                    |

Release and lifecycle information as of 25 November 2026.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://learn.microsoft.com\&sz=32)

Microsoft Learn+1

Although Java 25 is a newer LTS release, I would not introduce it directly into your existing production SHIR environment without compatibility testing.

Microsoft's Parquet documentation and general SHIR documentation do not provide identical Java version guidance. Java 11 is the conservative choice because it is explicitly recommended in the general SHIR prerequisites and troubleshooting guidance.

I have verified the published release information and installation syntax, but I have not tested these commands against your specific VM or SHIR build. Microsoft lists Windows Server 2022 as supported without explicitly distinguishing Server Core in the referenced prerequisites. I also could not independently download and hash the MSI through the browsing tool, so perform the signature and checksum verification on your VM.

**My recommendation for your environment:** Upgrade to Microsoft OpenJDK 11.0.33.1 LTS x64, completely uninstall AdoptOpenJDK 8u265, validate actual Parquet processing, and rerun your vulnerability scanner. Establish a quarterly Java security patching schedule and plan a future migration to a longer-supported Java LTS release once its SHIR compatibility is established.
