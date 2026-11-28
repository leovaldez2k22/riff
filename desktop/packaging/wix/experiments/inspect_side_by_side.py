"""Read the Windows Installer tables for two inert Riff layout fixtures."""

import argparse
import ctypes as ct
from ctypes import wintypes as wt
import json
from pathlib import Path

MSI = ct.WinDLL("msi.dll")
HANDLE = wt.UINT

MSI.MsiOpenDatabaseW.argtypes = (wt.LPCWSTR, wt.LPCWSTR, ct.POINTER(HANDLE))
MSI.MsiDatabaseOpenViewW.argtypes = (HANDLE, wt.LPCWSTR, ct.POINTER(HANDLE))
MSI.MsiViewExecute.argtypes = (HANDLE, HANDLE)
MSI.MsiViewFetch.argtypes = (HANDLE, ct.POINTER(HANDLE))
MSI.MsiRecordGetStringW.argtypes = (HANDLE, wt.UINT, wt.LPWSTR, ct.POINTER(wt.DWORD))
MSI.MsiCloseHandle.argtypes = (HANDLE,)


def checked(code):
    if code != 0:
        raise OSError(f"Windows Installer returned {code}")


def rows(database, table, *columns):
    quote = chr(96)
    fields = ", ".join(quote + col + quote for col in columns)
    view = HANDLE()
    checked(MSI.MsiDatabaseOpenViewW(database, f"SELECT {fields} FROM {quote}{table}{quote}", ct.byref(view)))
    result = []
    try:
        checked(MSI.MsiViewExecute(view, 0))
        while True:
            record = HANDLE()
            code = MSI.MsiViewFetch(view, ct.byref(record))
            if code == 259:  # ERROR_NO_MORE_ITEMS
                return result
            checked(code)
            try:
                fields = []
                for index in range(1, len(columns) + 1):
                    value = ct.create_unicode_buffer(4096)
                    length = wt.DWORD(len(value))
                    checked(MSI.MsiRecordGetStringW(record, index, value, ct.byref(length)))
                    fields.append(value.value)
                result.append(tuple(fields))
            finally:
                MSI.MsiCloseHandle(record)
    finally:
        MSI.MsiCloseHandle(view)


def inspect(path):
    database = HANDLE()
    checked(MSI.MsiOpenDatabaseW(str(path), None, ct.byref(database)))
    try:
        tables = {table for table, in rows(database, "_Tables", "Name")}
        props = dict(rows(database, "Property", "Property", "Value"))
        directories = {name: (parent, target.split("|")[-1])
                       for name, parent, target in rows(database, "Directory", "Directory", "Directory_Parent", "DefaultDir")}
        component, guid, directory, keypath = rows(database, "Component", "Component", "ComponentId", "Directory_", "KeyPath")[0]
        registry, root, key, name, owner = rows(database, "Registry", "Registry", "Root", "Key", "Name", "Component_")[0]
        file_name, file_component = rows(database, "File", "FileName", "Component_")[0]
        remove_file, remove_component, remove_directory, remove_mode = rows(
            database, "RemoveFile", "FileName", "Component_", "DirProperty", "InstallMode"
        )[0]
        actions = {action for action, in rows(database, "InstallExecuteSequence", "Action")}
        assert not props.get("ALLUSERS"), "Package requests machine-wide install"
        assert "Upgrade" not in tables and "RemoveExistingProducts" not in actions
        assert "CustomAction" not in tables
        assert directories[directory][0] == "Versions"
        assert directories["Versions"] == ("FixtureRoot", "versions")
        assert directories["FixtureRoot"][0] == "LocalAppDataFolder"
        assert registry == keypath and root == "1" and owner == file_component == remove_component == component
        assert not remove_file and remove_directory == directory and remove_mode == "2"
        return {
            "product": props["ProductCode"],
            "version": props["ProductVersion"],
            "upgrade_family": props["UpgradeCode"],
            "version_directory": directories[directory][1],
            "payload": file_name.split("|")[-1],
            "component": guid,
            "hkcu_key": key,
            "registry_value": name,
            "per_user": True,
            "removes_existing_products": False
        }
    finally:
        MSI.MsiCloseHandle(database)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("packages", type=Path, nargs=2)
    args = parser.parse_args()
    first, second = result = [inspect(path) for path in args.packages]
    for field in ("product", "version", "version_directory", "component", "hkcu_key"):
        assert first[field] != second[field], f"The packages share {field}"
    assert first["upgrade_family"] == second["upgrade_family"]
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
