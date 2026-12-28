<#
.SYNOPSIS
    Copies a new random password to the clipboard, without showing it.

.DESCRIPTION
    For the passwords in the git-ignored .env file (see .env.example). The password has letters and digits only,
    because docker compose changes a value that contains $ or #. It comes from the operating system's cryptographic
    random number generator. Nothing is written to a file or to the screen, but the password stays on the clipboard,
    and in Windows clipboard history (Win+V) if that is on.

.PARAMETER Length
    Number of characters, 16 to 128. The default, 32, is about 190 bits.

.EXAMPLE
    .\scripts\new-password.ps1
#>
[CmdletBinding()]
param(
    [ValidateRange(16, 128)]
    [int]$Length = 32
)

$ErrorActionPreference = 'Stop'
$characters = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789'
# Bytes from here up are skipped, so that every character is equally likely.
$limit = 256 - (256 % $characters.Length)

$random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try {
    $password = New-Object System.Text.StringBuilder
    $byte = New-Object byte[] 1
    while ($password.Length -lt $Length) {
        $random.GetBytes($byte)
        if ($byte[0] -lt $limit) { [void]$password.Append($characters[$byte[0] % $characters.Length]) }
    }
} finally {
    $random.Dispose()
}

# With -Verbose, -WhatIf or -Confirm, also when set for the whole session, Set-Clipboard would show the start of
# the password.
Set-Clipboard -Value $password.ToString() -Verbose:$false -WhatIf:$false -Confirm:$false
Write-Host "A new $Length-character password is on the clipboard. Paste it into .env, then copy something else."
