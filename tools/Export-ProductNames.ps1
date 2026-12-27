param(
    [Parameter(Mandatory)][string]$RecipeDirectory,
    [string]$Output = "$PSScriptRoot/../src/main/resources/org/chamomilo/wurmcook/products.tsv"
)
# Optional developer import. The client and normal builds use the checked-in
# index, never a server installation. Only output naming metadata is retained.
$ErrorActionPreference = 'Stop'
$directory = (Resolve-Path -LiteralPath $RecipeDirectory).Path
$rows = foreach ($path in ([IO.Directory]::GetFiles($directory,'*.json') | Sort-Object)) {
    $recipe = [IO.File]::ReadAllText($path) | ConvertFrom-Json
    $r = $recipe.result
    if (!$r.id) { continue }
    $name = $recipe.name.ToLowerInvariant()
    $pattern = if ($r.name) { $r.name } else { $r.id }
    $group = '-'
    if ($pattern.Contains('$')) {
        $group = switch ($r.refmaterial) {
            'any cereal' { 'cereal' }
            'flour'      { 'cereal' }
            'any meat'   { 'meat' }
            'meat'       { 'meat' }
            default      { throw "Unknown material for $name" }
        }
        $pattern = $pattern.Replace('$','*')
    } elseif ($pattern.Contains('#')) {
        $source = if ($r.refrealtemplate) { $r.refrealtemplate } else { $r.realtemplate }
        if ($source -like 'any *') { $group = $source.Substring(4) }
        elseif ($source -eq 'mushroom') { $group = 'mushroom' }
        elseif ($r.refrealtemplate) {
            $group = switch ($source) {
                'fish fillet' { 'fish' }
                'fruit juice' { 'juice' }
                'sausage'     { 'sausage' }
                { $_ -in 'brandy','gin' } { $name.Split(' ')[0] }
                default { throw "Unknown template for $name" }
            }
        }
        $replacement = if ($group -eq '-') { $source } else { '*' }
        $pattern = $pattern.Replace('#',$replacement)
    } elseif ($r.id -like 'any *') {
        $group = $r.id.Substring(4)
        $pattern = '*'
    } elseif ($r.refmaterial -in 'any cereal','flour','dough','slice of bread') {
        $group = 'cereal'
        $pattern = "* $pattern"
    } elseif ($r.refmaterial -eq 'any meat' -and !$r.name) {
        $group = 'meat'
        $pattern = "* $pattern"
    }
    foreach ($state in $r.pstate,$r.cstate) {
        if ($state -and $state -ne 'none') { $pattern = "$state $pattern" }
    }
    if ($name -eq $pattern -and $r.id -notin 'fruit juice','biscuit','jam','pickle','pasta','scone','cooking oil','broth','vinegar') { continue }
    # A literal real template can itself denote a group (e.g. WU-0853).
    # Keep both the literal name and the member-specific spelling.
    $literal = if ($r.realtemplate -and $r.name -like '*#*' -and $pattern.Contains('*')) {
        "`t"+$pattern.Replace('*',$r.realtemplate)
    } else { '' }
    "$name`t$($r.id)`t$group`t$pattern$literal"
}
if (!$rows) { throw 'No product names found' }
[IO.File]::WriteAllLines([IO.Path]::GetFullPath($Output),[string[]]($rows | Select-Object -Unique),[Text.UTF8Encoding]::new($false))
