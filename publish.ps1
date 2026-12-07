# ChronoForge 1-Click Publisher -> https://github.com/valdes1302/chronoforge-faces
$ErrorActionPreference = "Stop"

$GithubUser = "valdes1302"
$GithubRepo = "chronoforge-faces"
$HubPackage = "com.vlad.watchfacehub"
$ValidatorJar = "C:\Users\korostelevv.CENTAURA\Desktop\My soft\Watch\validator-push-cli-1.1.0-alpha01.jar"
$Root = $PSScriptRoot

$Faces = @(
    @{
        Module   = "watchface_casio_a168"
        Id       = "retro_lcd_v5"
        OutName  = "retro_lcd_v4"
        Title    = "Retro LCD Full v5"
        Subtitle = "Полноэкранный LCD | 5 слотов | RU/EN"
    },
    @{
        Module   = "watchface_elektronika"
        Id       = "elektronika"
        OutName  = "elektronika"
        Title    = "Электроника Ретро"
        Subtitle = "6 цветовых схем | Живые ПН-ВС | 4 слота"
    }
)

$Catalog = @()

foreach ($f in $Faces) {
    $modPath = Join-Path $Root $f.Module
    if (-not (Test-Path $modPath)) { continue }

    $apkFile = Get-ChildItem (Join-Path $modPath "build") -Recurse -Filter "*release*.apk" -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1

    if (-not $apkFile) {
        Write-Host "Пропуск $($f.Module): нет release APK (сначала собери assembleRelease)" -ForegroundColor Yellow
        continue
    }

    Write-Host "Проверяю $($f.Module) ($($apkFile.Name))..." -ForegroundColor Cyan
    $out = java -jar "$ValidatorJar" --apk_path="$($apkFile.FullName)" --package_name=$HubPackage 2>&1 | Out-String
    $m = [regex]::Match($out, "generated token:\s*(\S+)")
    if (-not $m.Success) {
        Write-Host $out -ForegroundColor Red
        throw "Валидация не пройдена для $($f.Module)!"
    }
    $token = $m.Groups[1].Value.Trim()

    $apkName = "$($f.OutName).apk"
    $pngName = "$($f.OutName).png"
    Copy-Item $apkFile.FullName (Join-Path $Root $apkName) -Force

    $prevSrc = Join-Path $modPath "src\main\res\drawable\preview.png"
    if (Test-Path $prevSrc) {
        Copy-Item $prevSrc (Join-Path $Root $pngName) -Force
    }

    $Catalog += [ordered]@{
        id         = $f.Id
        title      = $f.Title
        subtitle   = $f.Subtitle
        previewUrl = "https://raw.githubusercontent.com/$GithubUser/$GithubRepo/main/$pngName"
        apkUrl     = "https://raw.githubusercontent.com/$GithubUser/$GithubRepo/main/$apkName"
        token      = $token
    }
    Write-Host "  OK -> $apkName (токен получен)" -ForegroundColor Green
}

$json = ConvertTo-Json -InputObject @($Catalog) -Depth 4
[System.IO.File]::WriteAllText((Join-Path $Root "catalog.json"), $json, (New-Object System.Text.UTF8Encoding($false)))

Write-Host "`nОтправляю на GitHub..." -ForegroundColor Cyan
Push-Location $Root
git add -A
git commit -m "Update ChronoForge watch faces ($(Get-Date -Format 'yyyy-MM-dd HH:mm'))"
git push -u origin main
Pop-Location
Write-Host "`nГотово! Подожди 15-20 сек и нажми Обновить в ChronoForge на телефоне." -ForegroundColor Green
