set -eu

export LC_ALL=C
export LANG=C

root=/usr/lib/mysqlsh

if rpm -q mysql-shell >/dev/null 2>&1; then
    echo MYSQL_SHELL_PACKAGE_STILL_INSTALLED
    exit 1
fi

if command -v mysqlsh >/dev/null 2>&1; then
    echo MYSQL_SHELL_EXECUTABLE_STILL_PRESENT
    exit 1
fi

test -d "$root"
test ! -L "$root"

unexpected=$(find "$root" ! -type d ! -type f -print)

if [ -n "$unexpected" ]; then
    echo UNEXPECTED_FILESYSTEM_OBJECTS
    printf '%s\n' "$unexpected"
    exit 1
fi

count=$(find "$root" -type f | wc -l)

echo RESIDUAL_FILE_COUNT="$count"

test "$count" -eq 125

find "$root" -type f -print > /tmp/mysqlsh-residual-files.txt

while IFS= read -r file; do

    case "$file" in
        */__pycache__/*.pyc)
            ;;
        *)
            echo UNEXPECTED_NON_CACHE_FILE="$file"
            exit 1
            ;;
    esac

    if owner=$(rpm -qf "$file" 2>&1); then
        echo PACKAGE_OWNED_FILE="$file"
        echo OWNER="$owner"
        exit 1
    else
        case "$owner" in
            *"is not owned by any package"*)
                ;;
            *)
                echo RPM_OWNERSHIP_CHECK_FAILED="$file"
                echo "$owner"
                exit 1
                ;;
        esac
    fi

done < /tmp/mysqlsh-residual-files.txt

rm /tmp/mysqlsh-residual-files.txt

echo ALL_125_RESIDUAL_FILES_VALIDATED
find /usr/lib/mysqlsh -type f -name '*.pyc' -delete

find /usr/lib/mysqlsh -depth -type d -empty -delete

test ! -e /usr/lib/mysqlsh

echo MYSQL_SHELL_RESIDUAL_CLEANUP_PASS