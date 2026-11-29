/*
 * SPDX-License-Identifier: GPL-3.0-only
 * MuseScore-Studio-CLA-applies
 *
 * MuseScore Studio
 * Music Composition & Notation
 *
 * Copyright (C) 2026 MuseScore Limited and others
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License version 3 as
 * published by the Free Software Foundation.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

pragma ComponentBehavior: Bound

import QtQuick

import Muse.Dock
import Muse.Interactive

// Mobile window shell.
//
// The desktop shell puts the page tabs (Home / Score / Publish) in a dock
// toolbar and gives every page its own dock toolbars and dock panels. On a
// phone that chrome takes more room than the score itself, so the touch build
// keeps the same page mechanism but only the pages: each page draws its own
// compact header and puts the extra tools into overlays.
DockWindow {
    id: root

    objectName: "MobileWindowContent"

    onPageLoaded: {
        interactiveProvider.onPageOpened()
    }

    InteractiveProvider {
        id: interactiveProvider

        topParent: root

        onRequestedDockPage: function(uri, params) {
            root.loadPage(uri, params)
        }
    }

    pages: [
        MobileHomePage {},

        MobileNotationPage {}
    ]
}