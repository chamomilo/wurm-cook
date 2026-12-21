param([string]$Root = (Split-Path $PSScriptRoot -Parent))
$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.Drawing
$assetRoot=Join-Path $Root 'src/main/resources/org/chamomilo/wurmcook/art'
[void](New-Item -ItemType Directory -Force -Path $assetRoot)
$html=[IO.File]::ReadAllText((Join-Path $Root 'output/cottage-pie.html'))
$icons=[regex]::Matches($html,'--inv-([a-z0-9-]+):url\(data:image/png;base64,([A-Za-z0-9+/=]+)\)')
if($icons.Count -lt 80){throw 'Approved mockup icon catalogue is missing'}
foreach($icon in $icons){
    [IO.File]::WriteAllBytes((Join-Path $assetRoot ('inv-'+$icon.Groups[1].Value+'.png')),
        [Convert]::FromBase64String($icon.Groups[2].Value))
}
function Export-CookPng([string]$Source,[string]$Name,[int]$Width,[int]$Height) {
    $image=[Drawing.Image]::FromFile((Join-Path $Root $Source))
    $bitmap=[Drawing.Bitmap]::new($Width,$Height,[Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $graphics=[Drawing.Graphics]::FromImage($bitmap)
    try {
        $graphics.CompositingMode=[Drawing.Drawing2D.CompositingMode]::SourceCopy
        $graphics.InterpolationMode=[Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
        $graphics.DrawImage($image,0,0,$Width,$Height)
        $bitmap.Save((Join-Path $assetRoot ($Name+'.png')),[Drawing.Imaging.ImageFormat]::Png)
    } finally { $graphics.Dispose();$bitmap.Dispose();$image.Dispose() }
}
foreach($section in 'book','vessel','heat','food','tool') {
    foreach($file in Get-ChildItem (Join-Path $Root "docs/mockups/kitchen/parts/$section") -Filter '*.png') {
        $relative=$file.FullName.Substring($Root.Length+1)
        Export-CookPng $relative "$section-$($file.BaseName)" 427 $(if($section -eq 'book'){716}else{358})
    }
}
Export-CookPng 'docs/mockups/kitchen/art/measuring-jug.png' 'jug-art' 512 512
Export-CookPng 'docs/mockups/kitchen/art/cereals.png' 'cereals' 512 512
Export-CookPng 'docs/mockups/cottage/art/food.png' 'food' 640 640
Export-CookPng 'docs/mockups/cottage/art/objects.png' 'objects' 640 640
$sceneCount=(Get-ChildItem -LiteralPath $assetRoot -File -Filter '*.png' | Where-Object Name -NotLike 'inv-*').Count
Write-Output "Prepared $($icons.Count) approved icons and $sceneCount scene/atlas images."
