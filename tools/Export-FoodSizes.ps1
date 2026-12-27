param(
    [Parameter(Mandatory)][string]$Templates,
    [string]$Output = "$PSScriptRoot/../src/main/resources/org/chamomilo/wurmcook/food-sizes.tsv"
)
# Optional import from the Remastered item audit (templates-with-sizes.json).
# Normal builds ship the reduced index and need no server files.
$ErrorActionPreference = 'Stop'
$items = Get-Content -LiteralPath $Templates -Raw | ConvertFrom-Json
$rows = foreach ($item in ($items | Sort-Object templateId)) {
    $flags = $item.itemTypes
    # Liquids and the bulk placeholder use grams. Food groups are not items.
    if ($flags -contains 26 -or $flags -contains 208 -or $item.templateId -eq 669) { continue }
    if (!($flags -match '^(5|74|82|118|212|217|223)$') -and
            $item.name -notin 'fat','gland','bladder','kelp','beeswax','wemp seed','reed seed') { continue }
    if ($item.dimensions.Count -ne 3 -or ($item.dimensions | Where-Object { $_ -lt 1 })) {
        throw "Missing dimensions for $($item.name)"
    }
    # Only ITEM_TYPE_COMBINE resizes a solid when its weight changes.
    $base = if ($flags -contains 46) { $item.weight } else { 0 }
    @($item.iconId,$item.name,$item.dimensions[0],$item.dimensions[1],$item.dimensions[2],$base) -join "`t"
}
if (!$rows) { throw 'No solid food templates found' }
[IO.File]::WriteAllLines([IO.Path]::GetFullPath($Output),[string[]]$rows,[Text.UTF8Encoding]::new($false))
