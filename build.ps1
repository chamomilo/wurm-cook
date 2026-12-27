param(
    [string]$Jdk = 'C:/projects/tools/temurin8/jdk8u492-b09',
    [string]$Client = 'C:/projects/Wurm-HUD-remastered/dependencies/local/client',
    [string]$RuntimeLib = 'C:/projects/Wurm-HUD-remastered/dependencies/local/runtime/lib',
    [string]$JavaFx = 'C:/projects/Wurm-HUD-remastered/dependencies/local/javafx/jfxrt.jar',
    [string]$Remastered = 'C:/projects/Wurm-HUD-remastered/dist/wurm-hud-remastered.zip',
    [string]$UiKitRoot = 'C:/projects/tools/high-res-ui'
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
function Invoke-CookTool([string]$Program, [string[]]$Arguments) {
    & "$Jdk/bin/$Program.exe" @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program failed ($LASTEXITCODE)" }
}
Push-Location $PSScriptRoot
try {
    $version = (ConvertFrom-StringData (Get-Content 'version.properties' -Raw)).version
    if ($version -notmatch '^\d+\.\d+\.\d+$') { throw 'Invalid version.properties' }
    $provider = (Resolve-Path -LiteralPath $Remastered).Path
    $uiVersion = '0.5.0'
    $uiJar = (Resolve-Path -LiteralPath "$UiKitRoot/dist/chamomilo-ui-$uiVersion.jar").Path
    $libraries = @('client-patched.jar','common.jar','modlauncher.jar','javassist.jar') |
        ForEach-Object { (Resolve-Path -LiteralPath "$Client/$_").Path }
    $cp = $libraries -join ';'
    $work = Join-Path $PSScriptRoot ('build/' + [guid]::NewGuid().ToString('N'))
    $classes = "$work/classes"
    $stage = "$work/stage"
    $jar = "$stage/mods/wurm-cook/wurm-cook.jar"
    $zip = "$work/WURM KITCHEN.zip"
    [void](New-Item -ItemType Directory -Force -Path "$stage/mods/wurm-cook","$work/tests","$work/home","dist","output")
    if ($provider.EndsWith('.zip')) {
        $reference = [IO.Compression.ZipFile]::OpenRead($provider)
        try {
            $provider = "$work/wurm-hud-remastered.jar"
            $entries = @($reference.Entries | Where-Object {
                $_.FullName -match '^mods/wurm-hud-remastered/wurm-hud-remastered(-[0-9.]+)?\.jar$'
            })
            if ($entries.Count -ne 1) { throw 'Expected a single Remastered provider JAR' }
            [IO.Compression.ZipFileExtensions]::ExtractToFile($entries[0],$provider)
        } finally { $reference.Dispose() }
    }
    [void](New-Item -ItemType Directory -Path $classes)
    $sources = (Get-ChildItem 'src/main/java' -Recurse -Filter '*.java').FullName
    Invoke-CookTool javac (@('-encoding','UTF-8','-cp',"$cp;$provider;$uiJar",'-d',$classes) + $sources)
    [void](New-Item -ItemType Directory -Force -Path "$classes/org/chamomilo/wurmcook")
    Copy-Item -LiteralPath 'src/main/resources/org/chamomilo/wurmcook/ingredients.properties' -Destination "$classes/org/chamomilo/wurmcook/ingredients.properties"
    Copy-Item -LiteralPath 'src/main/resources/org/chamomilo/wurmcook/products.tsv' -Destination "$classes/org/chamomilo/wurmcook/products.tsv"
    Copy-Item -LiteralPath 'src/main/resources/org/chamomilo/wurmcook/food-sizes.tsv' -Destination "$classes/org/chamomilo/wurmcook/food-sizes.tsv"
    $danky = "$classes/org/chamomilo/wurmcook/danky.tsv"
    if (Test-Path -LiteralPath "$PSScriptRoot/docs/data/dank-recipe-book.md") {
        & "$PSScriptRoot/tools/Export-Danky.ps1" "$PSScriptRoot/docs/data/dank-recipe-book.md" $danky
    } else {
        # Source distributions include the same compact index as the runtime JAR.
        Copy-Item -LiteralPath 'src/main/resources/org/chamomilo/wurmcook/danky.tsv' -Destination $danky
    }
    Copy-Item -LiteralPath 'src/main/resources/org/chamomilo/wurmcook/art' -Destination "$classes/org/chamomilo/wurmcook/art" -Recurse
    # Reduce templates to item capabilities, type names and container model prefixes. No recipes or UI.
    $catalog = [IO.Compression.ZipFile]::OpenRead($provider)
    try {
        $table = $catalog.GetEntry('org/highreshud/client/craft/templates.tsv')
        $reader = [IO.StreamReader]::new($table.Open())
        try {
            $rules = while ($null -ne ($line = $reader.ReadLine())) {
                $row = $line.Split("`t")
                if ($row.Length -lt 8 -or $row[0] -notmatch '^\d+$') { continue }
                $flags = $row[7].Split(',')
                if ($flags -contains '208') { continue } # ingredient group, never an actual output
                $mask = 0
                foreach ($id in @(212,82,146,5,26,33,1)) {
                    $mask = ($mask * 2) + [int]($flags -contains [string]$id)
                }
                # Body/equipment slots, no-put, unfired clay, fishing reels, lines and hooks.
                if (($mask -band 1) -and $row[7] -match '(^|,)(8|63|170|196|250|251|253)(,|$)') {
                    $mask = $mask -bor 128
                }
                $model = if (($mask -band 1) -and $row[6] -ne 'model.') { $row[6] } else { '' }
                "$($row[3])`t$mask`t$model`t$($row[1])"
            }
        } finally { $reader.Dispose() }
        if ($rules.Count -lt 1000) { throw 'Incomplete WU item flag table' }
        Set-Content "$classes/org/chamomilo/wurmcook/output.tsv" -Encoding ASCII -Value ($rules | Sort-Object -Unique)
    } finally { $catalog.Dispose() }
    # Keep the public SDK separate from the optional, privately relocated Remastered provider.
    [IO.Compression.ZipFile]::ExtractToDirectory($uiJar,$classes)
    Set-Content -LiteralPath "$work/manifest.mf" -Encoding ASCII -Value "Implementation-Title: WURM KITCHEN`nImplementation-Version: $version`nHigh-Res-UI-Version: $uiVersion`n"
    Invoke-CookTool jar @('cfm',$jar,"$work/manifest.mf",'-C',$classes,'.')
    & "$UiKitRoot/tools/Verify-UiKitEmbedding.ps1" -ModJar $jar -ReferenceJar $uiJar
    $mod = [IO.Compression.ZipFile]::OpenRead($jar)
    try {
        if ($mod.Entries.FullName -match 'RemasteredUi_|/HighRes|/remastered/|^org/wurmhighres/') {
            throw 'Provider code must stay in the Remastered JAR'
        }
    } finally { $mod.Dispose() }
    $descriptor = (Get-Content -LiteralPath 'mods/wurm-cook.properties' -Raw).Replace('@version@',$version)
    Set-Content -LiteralPath "$stage/mods/wurm-cook.properties" -Encoding ASCII -Value $descriptor
    [IO.Compression.ZipFile]::CreateFromDirectory($stage,$zip)
    $archive = [IO.Compression.ZipFile]::OpenRead($zip)
    try {
        $entries = @($archive.Entries | ForEach-Object { $_.FullName.Replace('\','/') })
        if ($entries.Count -ne 2 -or $entries -notcontains 'mods/wurm-cook.properties' -or
                $entries -notcontains 'mods/wurm-cook/wurm-cook.jar') { throw "Unexpected ZIP entries: $entries" }
    } finally { $archive.Dispose() }
    Invoke-CookTool javac @('-encoding','UTF-8','-cp',$cp,'-d',"$work/tests",'src/test/java/LoaderProbe.java')
    foreach ($mode in 'vanilla','remastered') {
        $test = "$work/loader-$mode"
        [IO.Compression.ZipFile]::ExtractToDirectory($zip,$test)
        if ($mode -eq 'remastered') {
            [void](New-Item -ItemType Directory -Path "$test/mods/wurm-hud-remastered")
            Copy-Item -LiteralPath $provider -Destination "$test/mods/wurm-hud-remastered/wurm-hud-remastered.jar"
            Set-Content -LiteralPath "$test/mods/wurm-hud-remastered.properties" -Encoding ASCII -Value @(
                'classname=org.chamomilo.remastered.RemasteredMod','classpath=wurm-hud-remastered.jar',
                'sharedClassLoader=true','modules.highres-hud.enabled=true')
        }
        Push-Location $test
        try {
            Invoke-CookTool java @('-Xverify:all','-Djava.awt.headless=true',"-Duser.home=$work/home",'-cp',
                "$work/tests;$cp;$RuntimeLib/*;$JavaFx",'LoaderProbe',$version,$mode)
            if (!(Test-Path -LiteralPath "$test/loader.ok")) { throw 'Mod loader stopped early' }
            if ($mode -eq 'remastered') {
                $layoutCp = "$work/tests;$cp;$RuntimeLib/*;$JavaFx;$test/mods/wurm-cook/wurm-cook.jar;$test/mods/wurm-hud-remastered/wurm-hud-remastered.jar"
                Invoke-CookTool javac @('-encoding','UTF-8','-cp',$layoutCp,'-d',"$work/tests",
                    "$PSScriptRoot/src/test/java/WindowProbe.java","$PSScriptRoot/src/test/java/CookLayoutProbe.java",
                    "$PSScriptRoot/src/test/java/CookFeatureProbe.java","$PSScriptRoot/src/test/java/CookSnapshotPaint.java",
                    "$PSScriptRoot/src/test/java/CookIconProbe.java","$PSScriptRoot/src/test/java/CookFoodNamesProbe.java",
                    "$PSScriptRoot/src/test/java/CookInteractionProbe.java","$PSScriptRoot/src/test/java/CookScanProbe.java")
                Invoke-CookTool java @('-Xverify:all','-Djava.awt.headless=true',"-Duser.home=$work/home",
                    "-Dcook.preview.dir=$PSScriptRoot/output",'-cp',$layoutCp,'WindowProbe')
            }
        } finally { Pop-Location }
    }
    $distribution = Join-Path 'dist' (Split-Path -Leaf $zip)
    Copy-Item -LiteralPath $zip -Destination $distribution -Force
    Get-FileHash -LiteralPath $distribution
} finally { Pop-Location }
