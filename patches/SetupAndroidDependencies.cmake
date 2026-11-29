# SPDX-License-Identifier: GPL-3.0-only
# MuseScore-Studio-CLA-applies
#
# MuseScore Studio
# Music Composition & Notation
#
# Copyright (C) 2026 MuseScore Limited and others
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License version 3 as
# published by the Free Software Foundation.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with this program.  If not, see <https://www.gnu.org/licenses/>.

# Android dependency setup.
#
# muse_deps publishes prebuilt binaries for linux / windows / macos / wasm only,
# and building every dependency from source for Android would mean cross
# compiling autotools projects that this port does not need. Instead we bind
# the dependencies to what the platform already provides:
#
#   * zlib      - shipped inside the NDK sysroot
#   * freetype  - shipped with Qt (Qt6FreetypePrivate, static)
#   * harfbuzz  - shipped with Qt (Qt6HarfbuzzPrivate, static)
#   * libpng    - shipped with Qt (Qt6PngPrivate, static)
#   * header-only / single-file deps (picojson, pugixml, utfcpp, lodepng)
#               - fetched as sources, they compile with the same toolchain
#
# Everything else (ogg, flac, opus, lame, fdk-aac, msdfgen, kddockwidgets) is
# excluded by the app-android build configuration turning those modules off.

include(FetchContent)

set(FETCHCONTENT_BASE_DIR ${PROJECT_BINARY_DIR}/_deps)
set(FETCHCONTENT_QUIET OFF)

message(STATUS "[android deps] binding platform dependencies")


# The MuseScore side resolves some sources through the global property
# <dep>_SOURCE_DIR and expects the upstream layout <root>/<dep>. FetchContent
# strips that top level directory, so recreate it with a symlink.
function(_android_alias_source_dir name)
    FetchContent_GetProperties(${name})
    if (NOT ${name}_SOURCE_DIR)
        message(FATAL_ERROR "[android deps] ${name} was not populated")
    endif()

    set(_root "${PROJECT_BINARY_DIR}/_deps/${name}-root")
    file(MAKE_DIRECTORY "${_root}")
    if (NOT EXISTS "${_root}/${name}")
        file(CREATE_LINK "${${name}_SOURCE_DIR}" "${_root}/${name}" SYMBOLIC)
    endif()

    set_property(GLOBAL PROPERTY ${name}_SOURCE_DIR "${_root}")
endfunction()

###########################################
# zlib (NDK)
###########################################
find_package(ZLIB REQUIRED)

if (NOT TARGET zlib::zlib)
    add_library(zlib::zlib INTERFACE IMPORTED GLOBAL)
    target_link_libraries(zlib::zlib INTERFACE ZLIB::ZLIB)
    target_include_directories(zlib::zlib INTERFACE ${ZLIB_INCLUDE_DIRS})
endif()

# freetype calls find_package(ZLIB) on its own; make sure it resolves to the NDK one
set(ZLIB_FOUND TRUE)

###########################################
# freetype / harfbuzz / libpng (Qt bundled)
###########################################
find_package(Qt6 REQUIRED COMPONENTS FreetypePrivate HarfbuzzPrivate PngPrivate)

get_filename_component(_qt_android_prefix "${Qt6_DIR}/../../.." ABSOLUTE)
message(STATUS "[android deps] Qt prefix: ${_qt_android_prefix}")

# Qt exposes libpng only as a header module (Qt6::PngPrivate carries the
# includes, not the library), so point at the bundled static archive directly.
set(_qt_libpng "${_qt_android_prefix}/lib/libQt6BundledLibpng_${CMAKE_ANDROID_ARCH_ABI}.a")
if (NOT EXISTS "${_qt_libpng}")
    message(FATAL_ERROR "[android deps] Qt's bundled libpng not found at ${_qt_libpng}")
endif()

if (NOT TARGET freetype::freetype)
    add_library(freetype::freetype INTERFACE IMPORTED GLOBAL)
    # Qt's bundled FreeType has embedded-bitmap (PNG) support compiled in,
    # so the PNG and zlib symbols have to come along in this order.
    target_link_libraries(freetype::freetype INTERFACE
        Qt6::FreetypePrivate
        "${_qt_libpng}"
        ZLIB::ZLIB
    )
endif()

# Qt's bundled harfbuzz is built without the FreeType glue (no hb-ft.h), but the
# notation renderer shapes glyphs through hb-ft, so build harfbuzz from source
# against Qt's bundled FreeType.
FetchContent_Declare(harfbuzz
    URL https://github.com/harfbuzz/harfbuzz/releases/download/12.3.0/harfbuzz-12.3.0.tar.xz
    DOWNLOAD_EXTRACT_TIMESTAMP TRUE
)

# harfbuzz looks FreeType up with find_package(Freetype), which only understands
# a conventional <prefix>/include + <prefix>/lib layout. Qt keeps its bundled
# copy under include/QtFreetype and liblibQt6BundledFreetype, so expose a
# prefix that looks normal.
set(_ft_prefix "${PROJECT_BINARY_DIR}/_deps/freetype-prefix")
file(MAKE_DIRECTORY "${_ft_prefix}/include" "${_ft_prefix}/lib")

if (NOT EXISTS "${_ft_prefix}/include/ft2build.h")
    file(CREATE_LINK "${_qt_android_prefix}/include/QtFreetype/ft2build.h"
        "${_ft_prefix}/include/ft2build.h" SYMBOLIC)
endif()
if (NOT EXISTS "${_ft_prefix}/include/freetype")
    file(CREATE_LINK "${_qt_android_prefix}/include/QtFreetype/freetype"
        "${_ft_prefix}/include/freetype" SYMBOLIC)
endif()
if (NOT EXISTS "${_ft_prefix}/lib/libfreetype.a")
    file(CREATE_LINK "${_qt_android_prefix}/lib/libQt6BundledFreetype_${CMAKE_ANDROID_ARCH_ABI}.a"
        "${_ft_prefix}/lib/libfreetype.a" SYMBOLIC)
endif()

list(APPEND CMAKE_PREFIX_PATH "${_ft_prefix}")
set(FREETYPE_INCLUDE_DIR_freetype2 "${_ft_prefix}/include" CACHE PATH "" FORCE)
set(FREETYPE_INCLUDE_DIR_ft2build "${_ft_prefix}/include" CACHE PATH "" FORCE)
set(FREETYPE_LIBRARY "${_ft_prefix}/lib/libfreetype.a" CACHE FILEPATH "" FORCE)
set(FREETYPE_LIBRARY_RELEASE "${_ft_prefix}/lib/libfreetype.a" CACHE FILEPATH "" FORCE)
set(HB_HAVE_FREETYPE ON CACHE BOOL "" FORCE)
set(HB_BUILD_SUBSET OFF CACHE BOOL "" FORCE)
set(HB_BUILD_UTILS OFF CACHE BOOL "" FORCE)
set(HB_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON CACHE BOOL "" FORCE)

FetchContent_MakeAvailable(harfbuzz)

if (NOT TARGET harfbuzz::harfbuzz)
    add_library(harfbuzz::harfbuzz INTERFACE IMPORTED GLOBAL)
    if (TARGET harfbuzz)
        target_link_libraries(harfbuzz::harfbuzz INTERFACE harfbuzz)
    endif()
    target_include_directories(harfbuzz::harfbuzz INTERFACE
        "${harfbuzz_SOURCE_DIR}/src"
        "${harfbuzz_BINARY_DIR}/src"
    )
endif()

if (NOT TARGET libpng::libpng)
    add_library(libpng::libpng INTERFACE IMPORTED GLOBAL)
    target_link_libraries(libpng::libpng INTERFACE Qt6::PngPrivate "${_qt_libpng}" ZLIB::ZLIB)
endif()

###########################################
# Header-only / single-file sources
###########################################

set(_android_source_deps "")

if (MUE_BUILD_IMPEXP_MNX_MODULE OR TRUE)
    # picojson, pugixml and utfcpp are used by engraving / importexport
    list(APPEND _android_source_deps
        "picojson|https://github.com/kazuho/picojson/archive/111c9be5188f7350c2eac9ddaedd8cca3d7bf394.tar.gz"
        "pugixml|https://github.com/zeux/pugixml/releases/download/v1.15/pugixml-1.15.tar.gz"
        "utfcpp|https://github.com/nemtrif/utfcpp/archive/refs/tags/v4.1.1.tar.gz"
    )
endif()

foreach(_entry ${_android_source_deps})
    string(REPLACE "|" ";" _fields "${_entry}")
    list(GET _fields 0 _name)
    list(GET _fields 1 _url)

    FetchContent_Declare(${_name}
        URL ${_url}
        DOWNLOAD_EXTRACT_TIMESTAMP TRUE
    )
    FetchContent_MakeAvailable(${_name})
endforeach()

# picojson is header only, expose it the way the rest of the build expects
_android_alias_source_dir(picojson)

if (NOT TARGET picojson::picojson)
    FetchContent_GetProperties(picojson)
    add_library(picojson::picojson INTERFACE IMPORTED GLOBAL)
    target_include_directories(picojson::picojson INTERFACE ${picojson_SOURCE_DIR})
endif()

_android_alias_source_dir(utfcpp)

if (NOT TARGET utfcpp)
    FetchContent_GetProperties(utfcpp)
    add_library(utfcpp INTERFACE IMPORTED GLOBAL)
    target_include_directories(utfcpp INTERFACE ${utfcpp_SOURCE_DIR}/source)
endif()

if (NOT TARGET pugixml)
    message(FATAL_ERROR "[android deps] pugixml target was not created by FetchContent")
endif()

_android_alias_source_dir(pugixml)

###########################################
# lodepng (only when the XT font backend is enabled)
###########################################
if (MUSE_MODULE_DRAW_USE_FONTFACE_XT AND NOT TARGET lodepng::lodepng)
    FetchContent_Declare(lodepng
        URL https://github.com/lvandeve/lodepng/archive/ed6fe5825c6a4fbb7f58ab35a4231c7543cd452a.tar.gz
        DOWNLOAD_EXTRACT_TIMESTAMP TRUE
    )
    FetchContent_MakeAvailable(lodepng)

    _android_alias_source_dir(lodepng)
    get_property(_lodepng_src GLOBAL PROPERTY lodepng_SOURCE_DIR)

    add_library(lodepng STATIC ${_lodepng_src}/lodepng/lodepng.cpp)
    add_library(lodepng::lodepng ALIAS lodepng)
    target_include_directories(lodepng PUBLIC ${_lodepng_src}/lodepng)
endif()


###########################################
# KDDockWidgets (source, required by the app shell)
###########################################
FetchContent_Declare(kddockwidgets
    URL https://github.com/musescore/KDDockWidgets/archive/662d74a6d3c168dbc31883e56039539d865a316a.tar.gz
    DOWNLOAD_EXTRACT_TIMESTAMP TRUE
)

FetchContent_GetProperties(kddockwidgets)
if (NOT kddockwidgets_POPULATED)
    FetchContent_Populate(kddockwidgets)
endif()

_android_alias_source_dir(kddockwidgets)

function(kddockwidgets_add_to_build)
    if (TARGET kddockwidgets)
        return()
    endif()
    get_property(_src GLOBAL PROPERTY kddockwidgets_SOURCE_DIR)
    if (NOT BUILD_SHARED_LIBS)
        set(KDDockWidgets_STATIC ON CACHE BOOL "" FORCE)
    endif()
    set(KDDockWidgets_QT6 ON CACHE BOOL "" FORCE)
    set(KDDockWidgets_FRONTENDS "qtquick" CACHE STRING "" FORCE)
    set(KDDockWidgets_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(KDDockWidgets_TESTS OFF CACHE BOOL "" FORCE)
    set(CMAKE_DISABLE_FIND_PACKAGE_nlohmann_json TRUE)
    add_subdirectory("${_src}/kddockwidgets" kddockwidgets EXCLUDE_FROM_ALL)
endfunction()

message(STATUS "[android deps] done")