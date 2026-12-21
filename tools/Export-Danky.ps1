param([string]$Source, [string]$Destination)
# Read the normalized cards, not the contents index or the raw spreadsheet comments.
$roles = @{
    'Установка'='Cooker'; 'Контейнер'='Container'; 'Цель-посуда'='Container'
    'Активный продукт'='Active'; 'Материал'='Active'; 'Цель'='Target'
    'Инструмент'='Tool'; 'One or More'='One or more'; 'Zero or One'='Zero or one'
    'One of'='One of'; 'Mandatory'='Mandatory'; 'Any'='Any'; 'Optional'='Optional'
}
$ids = @{}
$links = @{}
$rows = [Collections.Generic.List[string]]::new()
foreach ($line in [IO.File]::ReadLines($Source)) {
    if ($line -match '^### ((?:WU|SK)-\d+)$') {
        $key = $Matches[1]
        if ($ids.ContainsKey($key)) { throw "Duplicate recipe $key" }
        $ids[$key] = $true
        $header = $true
    } elseif ($header -and $line -match '^\*\*(.+?)\*\* · (.+?) · ') {
        $rows.Add("Recipe`t$key`t$($Matches[1].Trim())`t$($Matches[2].Trim())")
        $header = $false
    } elseif ($line -match '^\| [A-Z]\d+ \|') {
        $cell = $line.Split('|')
        $group = $cell[2].Trim().Split('·')
        $role = $group[0].Trim()
        if ($role -eq 'Рука') { continue }
        if ($header -or !$roles.ContainsKey($role) -or $cell.Length -ne 15) { throw "Invalid $key row $line" }
        $name = $cell[3].Trim()
        $link = ''
        if ($name -match '^\[(.+)\]\(#((?:wu|sk)-\d+)\)$') {
            $name = $Matches[1]
            $link = $Matches[2].ToUpperInvariant()
            $links[$link] = $true
        }
        $count = $cell[7].Trim()
        if ($count -notmatch '^\d+$') { $count = '1' }
        # Multiple links identify alternative recipes for the same product.
        $name = $name -replace ' (\[[^\]]+\]\(#[^)]+\) *)+$',''
        $ratio = $cell[11].Trim()
        if ($ratio -notmatch '^\d+$') { $ratio = '0' }
        $rows.Add("$($roles[$role])`t$($group[1])`t$name`t$link`t$ratio`t$count")
    }
}
foreach ($link in $links.Keys) { if (!$ids.ContainsKey($link)) { throw "Missing recipe $link" } }
if ($ids.Count -ne 696 -or $header) { throw 'Incomplete Danky cookbook' }
[IO.File]::WriteAllLines($Destination, $rows, [Text.UTF8Encoding]::new($false))
