#pragma once
// Public Win32 ABI, absent from this MinGW header set:
// https://learn.microsoft.com/en-us/windows/win32/api/eventtoken/ns-eventtoken-eventregistrationtoken
typedef struct EventRegistrationToken { __int64 value; } EventRegistrationToken;
static_assert(sizeof(EventRegistrationToken)==8);
