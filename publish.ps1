# ChronoForge 1-Click Publisher (with Theme Variant Previews)
$ErrorActionPreference = "Stop"

$GithubUser = "valdes1302"
$GithubRepo = "chronoforge-faces"
$HubPackage = "com.vlad.watchfacehub"
$ValidatorJar = "C:\Users\korostelevv.CENTAURA\Desktop\My soft\Watch\validator-push-cli-1.1.0-alpha01.jar"
$Root = $PSScriptRoot
$RawBase = "https://raw.githubusercontent.com/$GithubUser/$GithubRepo/main"

$Faces = @(
    @{
        Module   = "watchface_casio_a168"
        Id       = "retro_lcd_v5"
        OutName  = "retro_lcd_v4"
        Title    = "Retro LCD Full v5"
        Subtitle = "Полноэкранный LCD | 5 слотов | RU/EN"
        Variants = @(
            @{ name = "Классика"; file = "previews/retro_lcd_0.png" },
            @{ name = "EL Бирюза"; file = "previews/retro_lcd_1.png" },
            @{ name = "Янтарь"; file = "previews/retro_lcd_2.png" },
            @{ name = "OLED Тёмный"; file = "previews/retro_lcd_3.png" },
            @{ name = "AOD"; file = "previews/retro_lcd_4.png" }
        )
    },
    @{
        Module   = "watchface_elektronika"
        Id       = "elektronika"
        OutName  = "elektronika"
        Title    = "Электроника Ретро"
        Subtitle = "6 цветовых схем | Живые ПН-ВС | 4 слота"
        Variants = @(
            @{ name = "Оригинал"; file = "previews/elektronika_0.png" },
            @{ name = "Олива"; file = "previews/elektronika_1.png" },
            @{ name = "Янтарь"; file = "previews/elektronika_2.png" },
            @{ name = "Бирюза EL"; file = "previews/elektronika_3.png" },
            @{ name = "Рубин"; file = "previews/elektronika_4.png" },
            @{ name = "Титан"; file = "previews/elektronika_5.png" }
        )
    }
)

$Catalog = @()

foreach ($f in $Faces) {
    $modPath = Join-Path $Root $f.Module
    if (-not (Test-Path $modPath)) { continue }

    $apkFile = Get-ChildItem (Join-Path $modPath "build") -Recurse -Filter "*release*.apk" -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1

    if (-not $apkFile) {
        Write-Host "Пропуск $($f.Module): нет release APK" -ForegroundColor Yellow
        continue
    }

    Write-Host "Проверяю $($f.Module)..." -ForegroundColor Cyan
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

    $vList = @()
    foreach ($v in $f.Variants) {
        if (Test-Path (Join-Path $Root $v.file)) {
            $vList += [ordered]@{
                name       = $v.name
                previewUrl = "$RawBase/$($v.file)"
            }
        }
    }

    $Catalog += [ordered]@{
        id         = $f.Id
        title      = $f.Title
        subtitle   = $f.Subtitle
        previewUrl = "$RawBase/$pngName"
        apkUrl     = "$RawBase/$apkName"
        token      = $token
        variants   = $vList
    }
    Write-Host "  OK -> $apkName (вариантов: $($vList.Count))" -ForegroundColor Green
}

$json = ConvertTo-Json -InputObject @($Catalog) -Depth 5
[System.IO.File]::WriteAllText((Join-Path $Root "catalog.json"), $json, (New-Object System.Text.UTF8Encoding($false)))

Write-Host "`nОтправляю на GitHub..." -ForegroundColor Cyan
Push-Location $Root
git add -A
git commit -m "Update ChronoForge catalog and previews ($(Get-Date -Format 'yyyy-MM-dd HH:mm'))"
git push -u origin main
Pop-Location
Write-Host "`nГотово! Нажми Обновить в ChronoForge на телефоне." -ForegroundColor Green
