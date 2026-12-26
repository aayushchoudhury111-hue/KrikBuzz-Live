#Requires -Version 5.1
[CmdletBinding()]
param(
    [Parameter(Position = 0)]
    [string]$Message = "Update Krikbuzz"
)

$ErrorActionPreference = "Stop"

function Invoke-DeploymentCommand {
    param(
        [Parameter(Mandatory = $true)][string]$FilePath,
        [string[]]$Arguments = @()
    )
    & $FilePath @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$FilePath failed with exit code $LASTEXITCODE."
    }
}

function Assert-NoEnvironmentFiles {
    param([string[]]$Paths)
    foreach ($path in $Paths) {
        # Allow the checked-in placeholder example, but reject real .env variants.
        if ($path -match '(^|[\\/])\.env(?:$|\.(?!example$).+)$') {
            throw "Refusing to deploy because an environment file is staged or would be staged: $path"
        }
    }
}

Push-Location -LiteralPath $PSScriptRoot
try {
    Write-Host "Running backend tests..."
    Push-Location -LiteralPath (Join-Path $PSScriptRoot "backend")
    try {
        Invoke-DeploymentCommand -FilePath ".\mvnw.cmd" -Arguments @("-q", "test")
    } finally {
        Pop-Location
    }

    Write-Host "Building frontend..."
    Push-Location -LiteralPath (Join-Path $PSScriptRoot "frontend")
    try {
        Invoke-DeploymentCommand -FilePath "npm.cmd" -Arguments @("run", "build")
    } finally {
        Pop-Location
    }

    $staged = @(Invoke-DeploymentCommand -FilePath "git" -Arguments @("-c", "core.quotePath=false", "diff", "--cached", "--name-only", "--no-renames", "--"))
    Assert-NoEnvironmentFiles -Paths $staged
    $modified = @(Invoke-DeploymentCommand -FilePath "git" -Arguments @("-c", "core.quotePath=false", "diff", "--name-only", "--no-renames", "--"))
    $untracked = @(Invoke-DeploymentCommand -FilePath "git" -Arguments @("-c", "core.quotePath=false", "ls-files", "--others", "--exclude-standard"))
    Assert-NoEnvironmentFiles -Paths ($modified + $untracked)

    Write-Host "Staging changes..."
    Invoke-DeploymentCommand -FilePath "git" -Arguments @("add", "-A")
    $staged = @(Invoke-DeploymentCommand -FilePath "git" -Arguments @("-c", "core.quotePath=false", "diff", "--cached", "--name-only", "--no-renames", "--"))
    Assert-NoEnvironmentFiles -Paths $staged

    if ($staged.Count -gt 0) {
        Write-Host "Committing changes..."
        Invoke-DeploymentCommand -FilePath "git" -Arguments @("commit", "-m", $Message)
    } else {
        Write-Host "No changes to commit."
    }

    Write-Host "Pushing to origin..."
    Invoke-DeploymentCommand -FilePath "git" -Arguments @("push", "origin", "HEAD")
} catch {
    Write-Error -Message $_.Exception.Message -ErrorAction Continue
    exit 1
} finally {
    Pop-Location
}
