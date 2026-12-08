# Запуск Java/Spring Boot backend-а (автоматически находит JDK из Android Studio).
if (-not $env:JAVA_HOME -and -not (Get-Command java -ErrorAction SilentlyContinue)) {
    $studioJdk = 'D:\Program Files\Android\Android Studio2\jbr'
    if (Test-Path "$studioJdk\bin\java.exe") {
        $env:JAVA_HOME = $studioJdk
    }
}
Set-Location $PSScriptRoot
& .\gradlew.bat bootRun
