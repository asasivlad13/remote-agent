!macro REMODESK_REMOVE_DATA DIRECTORY
    System::Call 'kernel32::GetFileAttributesW(w "${DIRECTORY}") i .r0 ?e'
    Pop $1

    ${If} $0 = -1
        ${If} $1 <> 2
        ${AndIf} $1 <> 3
            DetailPrint "Cannot access ${DIRECTORY}"
            StrCpy $3 1
        ${EndIf}
    ${Else}
        IntOp $2 $0 & 0x400

        ${If} $2 <> 0
            DetailPrint "Unexpected reparse point: ${DIRECTORY}"
            StrCpy $3 1
        ${Else}
            Delete "${DIRECTORY}\*.*"
            ClearErrors
            RMDir "${DIRECTORY}"

            ${If} ${Errors}
                DetailPrint "Cannot remove ${DIRECTORY}"
                StrCpy $3 1
            ${Else}
                DetailPrint "Removed ${DIRECTORY}"
            ${EndIf}
        ${EndIf}
    ${EndIf}
!macroend

!macro NSIS_HOOK_POSTUNINSTALL
    ${If} $DeleteAppDataCheckboxState = 1
    ${AndIf} $UpdateMode <> 1
        SetShellVarContext current

        Push $0
        Push $1
        Push $2
        Push $3

        StrCpy $3 0

        !insertmacro REMODESK_REMOVE_DATA "$LOCALAPPDATA\RemotePcAgent"
        !insertmacro REMODESK_REMOVE_DATA "$APPDATA\RemotePcAgent"

        ${If} $3 = 1
            Pop $3
            Pop $2
            Pop $1
            Pop $0

            SetErrorLevel 1
            Abort "RemoDesk application data could not be completely removed."
        ${EndIf}

        Pop $3
        Pop $2
        Pop $1
        Pop $0
    ${EndIf}
!macroend
