#!/usr/bin/env python3
"""Generate ios-native/CharlotteLuke.xcodeproj/project.pbxproj.

One project, three targets sharing the same Swift sources:
  CharlotteLuke     iOS app      com.charlotte.luke.native
  CharlotteLukeMac  macOS app    com.charlotte.luke.native.mac
  CharlotteLukeTests  iOS unit-test bundle (no host app; it compiles the
                      shared sources itself)

Deterministic UUIDs (md5 of the object key) so regenerating is a no-op.
Run from the ios-native directory. There is no Xcode on this VM; the
first real open is on Luke's Mac.
"""
import hashlib
import os

ROOT = os.path.dirname(os.path.abspath(__file__))

# The release version: the single integer in ios-native/VERSION.
# It is the Xcode build number (CURRENT_PROJECT_VERSION) for every
# target, and the cloud-build workflow tags the GitHub release
# apple-v<VERSION> from it. Bump it (one integer, no "v") for each
# new release you want published; the workflow refuses to publish
# over an existing apple-v tag, so a bump is what makes a new
# release possible. The in-app update check does not read this
# number — it compares commit SHAs — so a bump alone, without a
# new commit, changes nothing the app can see.
with open(os.path.join(ROOT, "VERSION")) as f:
    BUILD_NUMBER = f.read().strip()


def uid(key: str) -> str:
    return hashlib.md5(key.encode()).hexdigest()[:24].upper()


SHARED_SWIFT = [
    "CharlotteLuke/Shared/Theme.swift",
    "CharlotteLuke/Shared/Models.swift",
    "CharlotteLuke/Shared/ApiClient.swift",
    "CharlotteLuke/Shared/SessionStore.swift",
    "CharlotteLuke/Shared/QuestionRoomSocket.swift",
    "CharlotteLuke/Shared/MoodLogic.swift",
    "CharlotteLuke/Shared/BathroomLogic.swift",
    "CharlotteLuke/Shared/CalendarLogic.swift",
    "CharlotteLuke/Shared/PlantLogic.swift",
    "CharlotteLuke/Shared/GalleryLogic.swift",
    "CharlotteLuke/Shared/WhiteboardLogic.swift",
    "CharlotteLuke/Shared/VaultCrypto.swift",
    "CharlotteLuke/Shared/CustomMoodLogic.swift",
    "CharlotteLuke/Shared/CalendarSync.swift",
    "CharlotteLuke/Shared/PhotoCutout.swift",
    "CharlotteLuke/Shared/GamesLogic.swift",
    "CharlotteLuke/Shared/GamesData.swift",
    "CharlotteLuke/Shared/GamesApi.swift",
    "CharlotteLuke/Shared/TonePlayer.swift",
    "CharlotteLuke/Shared/Batch4Models.swift",
    "CharlotteLuke/Shared/Batch4Api.swift",
    "CharlotteLuke/Shared/Batch4Logic.swift",
    "CharlotteLuke/Shared/OpenWhenData.swift",
    "CharlotteLuke/Shared/GalleryUpload.swift",
    "CharlotteLuke/Shared/YoutubeUpload.swift",
    "CharlotteLuke/Shared/OfflineQueue.swift",
    "CharlotteLuke/Shared/OfflineStore.swift",
    "CharlotteLuke/Shared/OfflineSync.swift",
    "CharlotteLuke/Shared/UpdateCheck.swift",
    "CharlotteLuke/Shared/AppState.swift",
    "CharlotteLuke/Shared/Views/SharedViews.swift",
    "CharlotteLuke/Shared/Views/LoginView.swift",
    "CharlotteLuke/Shared/Views/HubView.swift",
    "CharlotteLuke/Shared/Views/MoodView.swift",
    "CharlotteLuke/Shared/Views/BathroomView.swift",
    "CharlotteLuke/Shared/Views/CalendarView.swift",
    "CharlotteLuke/Shared/Views/PlantView.swift",
    "CharlotteLuke/Shared/Views/GalleryView.swift",
    "CharlotteLuke/Shared/Views/VideoUploadView.swift",
    "CharlotteLuke/Shared/Views/WhiteboardView.swift",
    "CharlotteLuke/Shared/Views/VaultView.swift",
    "CharlotteLuke/Shared/Views/CustomMoodForm.swift",
    "CharlotteLuke/Shared/Views/GamesView.swift",
    "CharlotteLuke/Shared/Views/SaveTheHeartView.swift",
    "CharlotteLuke/Shared/Views/OurWordView.swift",
    "CharlotteLuke/Shared/Views/FourInARowView.swift",
    "CharlotteLuke/Shared/Views/BubblePopView.swift",
    "CharlotteLuke/Shared/Views/ColorTapView.swift",
    "CharlotteLuke/Shared/Views/BallCourseView.swift",
    "CharlotteLuke/Shared/Views/DateSpinnerView.swift",
    "CharlotteLuke/Shared/Views/WouldYouRatherView.swift",
    "CharlotteLuke/Shared/Views/FidgetBallsView.swift",
    "CharlotteLuke/Shared/Views/JournalView.swift",
    "CharlotteLuke/Shared/Views/WishlistView.swift",
    "CharlotteLuke/Shared/Views/BucketListView.swift",
    "CharlotteLuke/Shared/Views/TimelineView.swift",
    "CharlotteLuke/Shared/Views/MessagesView.swift",
    "CharlotteLuke/Shared/Views/LoveStoreView.swift",
    "CharlotteLuke/Shared/Views/AchievementsView.swift",
    "CharlotteLuke/Shared/Views/AdventView.swift",
    "CharlotteLuke/Shared/Views/PhotoOfTheDayView.swift",
    "CharlotteLuke/Shared/Views/MilestonesView.swift",
    "CharlotteLuke/Shared/Views/StoryView.swift",
    "CharlotteLuke/Shared/Views/OnThisDayView.swift",
    "CharlotteLuke/Shared/Views/SecretsView.swift",
    "CharlotteLuke/Shared/Views/WatchView.swift",
]

IOS_ONLY = ["CharlotteLuke/iOS/CharlotteLukeApp.swift"]
MAC_ONLY = ["CharlotteLuke/macOS/CharlotteLukeMacApp.swift"]
TEST_ONLY = ["CharlotteLukeTests/CharlotteLukeTests.swift", "CharlotteLukeTests/GamesTests.swift", "CharlotteLukeTests/Batch4Tests.swift", "CharlotteLukeTests/Batch5Tests.swift"]
ASSETS = "CharlotteLuke/Resources/Assets.xcassets"
PLISTS = ["CharlotteLuke/iOS/Info.plist", "CharlotteLuke/macOS/Info.plist"]

ALL_FILES = SHARED_SWIFT + IOS_ONLY + MAC_ONLY + TEST_ONLY + [ASSETS] + PLISTS


def file_type(path: str) -> str:
    if path.endswith(".swift"):
        return "sourcecode.swift"
    if path.endswith(".xcassets"):
        return "folder.assetcatalog"
    if path.endswith(".plist"):
        return "text.plist"
    return "text"


objects = []  # (id, comment, body)


def add(oid, comment, body):
    objects.append((oid, comment, body))


# --- File references -------------------------------------------------------
for path in ALL_FILES:
    add(uid(f"ref:{path}"), os.path.basename(path),
        f"isa = PBXFileReference; lastKnownFileType = {file_type(path)}; "
        f"path = {os.path.basename(path)}; sourceTree = \"<group>\";")

# XCTest framework (test target only)
add(uid("ref:XCTest"), "XCTest.framework",
    'isa = PBXFileReference; lastKnownFileType = wrapper.framework; '
    'name = XCTest.framework; path = System/Library/Frameworks/XCTest.framework; '
    'sourceTree = SDKROOT;')

# Product references
for name, ext, ftype in [("CharlotteLuke", "app", "wrapper.application"),
                         ("CharlotteLukeMac", "app", "wrapper.application"),
                         ("CharlotteLukeTests", "xctest", "wrapper.cfbundle")]:
    add(uid(f"product:{name}"), f"{name}.{ext}",
        f'isa = PBXFileReference; explicitFileType = {ftype}; '
        f'includeInIndex = 0; path = {name}.{ext}; sourceTree = BUILT_PRODUCTS_DIR;')

# --- Build files -----------------------------------------------------------
targets = {
    "CharlotteLuke": SHARED_SWIFT + IOS_ONLY,
    "CharlotteLukeMac": SHARED_SWIFT + MAC_ONLY,
    "CharlotteLukeTests": SHARED_SWIFT + TEST_ONLY,
}
for target, files in targets.items():
    for path in files:
        add(uid(f"build:{target}:{path}"), os.path.basename(path),
            f"isa = PBXBuildFile; fileRef = {uid(f'ref:{path}')} /* {os.path.basename(path)} */;")
    if target != "CharlotteLukeTests":
        add(uid(f"build:{target}:assets"), "Assets.xcassets",
            f"isa = PBXBuildFile; fileRef = {uid(f'ref:{ASSETS}')} /* Assets.xcassets */;")
add(uid("build:CharlotteLukeTests:XCTest"), "XCTest.framework",
    f"isa = PBXBuildFile; fileRef = {uid('ref:XCTest')} /* XCTest.framework */;")


def phase(oid, comment, kind, files):
    # An empty file list must be `files = ();` — emitting an empty
    # parenthesised list with a lone comma (`files = (\n\t\t\t\t,\n\t\t\t);`)
    # is a parse error and Xcode refuses to open the project at all
    # (first cloud build failed on exactly this, exit code 74).
    if not files:
        files_part = "files = (); "
    else:
        file_list = ",\n\t\t\t\t".join(f"{fid} /* {c} */" for fid, c in files)
        files_part = f"files = (\n\t\t\t\t{file_list},\n\t\t\t); "
    add(oid, comment,
        f"isa = {kind}; buildActionMask = 2147483647; {files_part}"
        "runOnlyForDeploymentPostprocessing = 0;")
    return oid


for target, files in targets.items():
    src = [(uid(f"build:{target}:{p}"), os.path.basename(p)) for p in files]
    phase(uid(f"phase:{target}:sources"), f"Sources {target}",
          "PBXSourcesBuildPhase", src)
    res = [(uid(f"build:{target}:assets"), "Assets.xcassets")] if target != "CharlotteLukeTests" else []
    phase(uid(f"phase:{target}:resources"), f"Resources {target}",
          "PBXResourcesBuildPhase", res)
    fw = [(uid("build:CharlotteLukeTests:XCTest"), "XCTest.framework")] if target == "CharlotteLukeTests" else []
    phase(uid(f"phase:{target}:frameworks"), f"Frameworks {target}",
          "PBXFrameworksBuildPhase", fw)

# --- Stamp build commit ----------------------------------------------------
# A run-script phase for both app targets that writes this build's git
# SHA into the BUILT app's Info.plist as GitCommitSHA, so the in-app
# update check (UpdateCheck.swift) knows what it was built from.
# It stamps the built plist, not the checked-in source one, so the
# working copy stays clean. If git is unavailable (an exported
# source tree), the stamp is "unknown" and the check says so plainly.
stamp_lines = [
    'SHA=$(git -C "${SRCROOT}/.." rev-parse HEAD 2>/dev/null || echo unknown)',
    'PLIST="${TARGET_BUILD_DIR}/${INFOPLIST_PATH}"',
    'if [ -f "$PLIST" ]; then',
    '  /usr/libexec/PlistBuddy -c "Set :GitCommitSHA $SHA" "$PLIST" 2>/dev/null || /usr/libexec/PlistBuddy -c "Add :GitCommitSHA string $SHA" "$PLIST"',
    'fi',
]
stamp_script = "\\n".join(stamp_lines).replace('"', '\\"')
for target in ("CharlotteLuke", "CharlotteLukeMac"):
    add(uid(f"phase:{target}:stamp"), "Stamp build commit",
        'isa = PBXShellScriptBuildPhase; buildActionMask = 2147483647; '
        'files = (); inputPaths = (); name = "Stamp build commit"; '
        'outputPaths = ("$(TARGET_BUILD_DIR)/$(INFOPLIST_PATH)",); '
        f'runOnlyForDeploymentPostprocessing = 0; shellPath = /bin/sh; shellScript = "{stamp_script}";')

# --- Groups ----------------------------------------------------------------
groups = {
    "CharlotteLuke": SHARED_SWIFT + IOS_ONLY + MAC_ONLY + [ASSETS] + PLISTS,
    "Shared": SHARED_SWIFT,
    "Views": [p for p in SHARED_SWIFT if "/Views/" in p],
    "iOS": IOS_ONLY + [PLISTS[0]],
    "macOS": MAC_ONLY + [PLISTS[1]],
    "Resources": [ASSETS],
    "CharlotteLukeTests": TEST_ONLY,
}


def group(oid, comment, children, path=None):
    kids = ",\n\t\t\t\t".join(f"{cid} /* {c} */" for cid, c in children)
    path_part = f"path = {path}; " if path else ""
    add(oid, comment,
        f"isa = PBXGroup; children = (\n\t\t\t\t{kids},\n\t\t\t); "
        f"{path_part}sourceTree = \"<group>\";")


group(uid("group:Views"), "Views",
      [(uid(f"ref:{p}"), os.path.basename(p)) for p in groups["Views"]], path="Views")
shared_children = ([(uid(f"ref:{p}"), os.path.basename(p)) for p in SHARED_SWIFT if "/Views/" not in p]
                   + [(uid("group:Views"), "Views")])
group(uid("group:Shared"), "Shared", shared_children, path="Shared")
group(uid("group:iOS"), "iOS",
      [(uid(f"ref:{p}"), os.path.basename(p)) for p in groups["iOS"]], path="iOS")
group(uid("group:macOS"), "macOS",
      [(uid(f"ref:{p}"), os.path.basename(p)) for p in groups["macOS"]], path="macOS")
group(uid("group:Resources"), "Resources",
      [(uid(f"ref:{ASSETS}"), "Assets.xcassets")], path="Resources")
app_children = ([(uid("group:Shared"), "Shared"), (uid("group:iOS"), "iOS"),
                 (uid("group:macOS"), "macOS"), (uid("group:Resources"), "Resources")])
group(uid("group:CharlotteLuke"), "CharlotteLuke", app_children, path="CharlotteLuke")
group(uid("group:CharlotteLukeTests"), "CharlotteLukeTests",
      [(uid(f"ref:{p}"), os.path.basename(p)) for p in TEST_ONLY],
      path="CharlotteLukeTests")
group(uid("group:Products"), "Products",
      [(uid(f"product:{n}"), f"{n}.{e}") for n, e in
       [("CharlotteLuke", "app"), ("CharlotteLukeMac", "app"), ("CharlotteLukeTests", "xctest")]])
group(uid("group:main"), "main",
      [(uid("group:CharlotteLuke"), "CharlotteLuke"),
       (uid("group:CharlotteLukeTests"), "CharlotteLukeTests"),
       (uid("group:Products"), "Products")])

# --- Build configurations --------------------------------------------------


def config(oid, name, settings):
    lines = "\n".join(f"\t\t\t\t{name_} = {value};" for name_, value in settings)
    add(oid, name, f"isa = XCBuildConfiguration; buildSettings = {{\n{lines}\n\t\t\t}}; name = {name};")


def config_list(oid, comment, configs):
    entries = ",\n\t\t\t\t".join(f"{cid} /* {c} */" for cid, c in configs)
    add(oid, comment,
        "isa = XCConfigurationList; buildConfigurations = (\n\t\t\t\t"
        f"{entries},\n\t\t\t); defaultConfigurationIsVisible = 0; "
        "defaultConfigurationName = Release;")


common_debug = [
    ("DEBUG_INFORMATION_FORMAT", "dwarf"),
    ("ENABLE_TESTABILITY", "YES"),
    ("GCC_C_LANGUAGE_STANDARD", "gnu17"),
    ("MTL_ENABLE_DEBUG_INFO", "INCLUDE_SOURCE"),
    ("MTL_FAST_MATH", "YES"),
    ("ONLY_ACTIVE_ARCH", "YES"),
    ("SWIFT_ACTIVE_COMPILATION_CONDITIONS", "DEBUG"),
    ("SWIFT_OPTIMIZATION_LEVEL", "-Onone"),
]
common_release = [
    ("DEBUG_INFORMATION_FORMAT", '"dwarf-with-dsym"'),
    ("ENABLE_TESTABILITY", "NO"),
    ("GCC_C_LANGUAGE_STANDARD", "gnu17"),
    ("MTL_ENABLE_DEBUG_INFO", "NO"),
    ("MTL_FAST_MATH", "YES"),
    ("SWIFT_OPTIMIZATION_LEVEL", "-O"),
]

project_base = [
    ("ALWAYS_SEARCH_USER_PATHS", "NO"),
    ("ASSETCATALOG_COMPILER_GENERATE_SWIFT_ASSET_SYMBOL_EXTENSIONS", "YES"),
    ("CLANG_ENABLE_MODULES", "YES"),
    ("CODE_SIGN_STYLE", "Automatic"),
    ("CURRENT_PROJECT_VERSION", BUILD_NUMBER),
    ("DEVELOPMENT_TEAM", '""'),
    ("ENABLE_USER_SCRIPT_SANDBOXING", "YES"),
    ("GCC_WARN_ABOUT_RETURN_TYPE", "YES_ERROR"),
    ("IPHONEOS_DEPLOYMENT_TARGET", "17.0"),
    ("MACOSX_DEPLOYMENT_TARGET", "14.0"),
    ("MARKETING_VERSION", "1.0"),
    ("SWIFT_VERSION", "5.0"),
]

for variant, extra in [("Debug", common_debug), ("Release", common_release)]:
    config(uid(f"config:project:{variant}"), variant, project_base + extra)
config_list(uid("configlist:project"), "Build configuration list for PBXProject",
            [(uid(f"config:project:{v}"), v) for v in ("Debug", "Release")])


def target_configs(target, base_settings):
    for variant, extra in [("Debug", common_debug), ("Release", common_release)]:
        config(uid(f"config:{target}:{variant}"), variant, base_settings + extra)
    config_list(uid(f"configlist:{target}"), f"Build configuration list for PBXNativeTarget \"{target}\"",
                [(uid(f"config:{target}:{v}"), v) for v in ("Debug", "Release")])


ios_base = [
    ("ASSETCATALOG_COMPILER_APPICON_NAME", "AppIcon"),
    ("ASSETCATALOG_COMPILER_GLOBAL_ACCENT_COLOR_NAME", "AccentColor"),
    ("CODE_SIGN_STYLE", "Automatic"),
    ("CURRENT_PROJECT_VERSION", BUILD_NUMBER),
    ("INFOPLIST_FILE", '"CharlotteLuke/iOS/Info.plist"'),
    ("IPHONEOS_DEPLOYMENT_TARGET", "17.0"),
    ("MARKETING_VERSION", "1.0"),
    ("PRODUCT_BUNDLE_IDENTIFIER", "com.charlotte.luke.native"),
    ("PRODUCT_NAME", '"$(TARGET_NAME)"'),
    ("SDKROOT", "iphoneos"),
    ("SUPPORTS_MAC_DESIGNED_FOR_IPHONE_IPAD", "YES"),
    ("SWIFT_VERSION", "5.0"),
    ("TARGETED_DEVICE_FAMILY", '"1,2"'),
]
mac_base = [
    ("ASSETCATALOG_COMPILER_APPICON_NAME", "AppIconMac"),
    ("ASSETCATALOG_COMPILER_GLOBAL_ACCENT_COLOR_NAME", "AccentColor"),
    ("CODE_SIGN_STYLE", "Automatic"),
    ("COMBINE_HIDPI_IMAGES", "YES"),
    ("CURRENT_PROJECT_VERSION", BUILD_NUMBER),
    ("INFOPLIST_FILE", '"CharlotteLuke/macOS/Info.plist"'),
    ("MACOSX_DEPLOYMENT_TARGET", "14.0"),
    ("MARKETING_VERSION", "1.0"),
    ("PRODUCT_BUNDLE_IDENTIFIER", "com.charlotte.luke.native.mac"),
    ("PRODUCT_NAME", '"$(TARGET_NAME)"'),
    ("SDKROOT", "macosx"),
    ("SWIFT_VERSION", "5.0"),
]
test_base = [
    ("BUNDLE_LOADER", '"$(TEST_HOST)"'),
    ("CODE_SIGN_STYLE", "Automatic"),
    ("CURRENT_PROJECT_VERSION", BUILD_NUMBER),
    ("GENERATE_INFOPLIST_FILE", "YES"),
    ("INFOPLIST_KEY_CFBundleDisplayName", '"Charlotte & Luke Tests"'),
    ("IPHONEOS_DEPLOYMENT_TARGET", "17.0"),
    ("MARKETING_VERSION", "1.0"),
    ("PRODUCT_BUNDLE_IDENTIFIER", "com.charlotte.luke.native.tests"),
    ("PRODUCT_NAME", '"$(TARGET_NAME)"'),
    ("SDKROOT", "iphoneos"),
    ("SWIFT_VERSION", "5.0"),
    ("TARGETED_DEVICE_FAMILY", '"1,2"'),
    ("TEST_HOST", '""'),
]
target_configs("CharlotteLuke", ios_base)
target_configs("CharlotteLukeMac", mac_base)
target_configs("CharlotteLukeTests", test_base)

# --- Targets ---------------------------------------------------------------
product_types = {
    "CharlotteLuke": "com.apple.product-type.application",
    "CharlotteLukeMac": "com.apple.product-type.application",
    "CharlotteLukeTests": "com.apple.product-type.bundle.unit-test",
}
for target in targets:
    phases = [
        (uid(f"phase:{target}:sources"), "Sources"),
        (uid(f"phase:{target}:frameworks"), "Frameworks"),
        (uid(f"phase:{target}:resources"), "Resources"),
    ]
    if target != "CharlotteLukeTests":
        # The stamp runs last, after the Info.plist is processed.
        phases.append((uid(f"phase:{target}:stamp"), "Stamp build commit"))
    phase_list = ",\n\t\t\t\t".join(f"{pid} /* {c} */" for pid, c in phases)
    add(uid(f"target:{target}"), target,
        f"isa = PBXNativeTarget; buildConfigurationList = {uid(f'configlist:{target}')} "
        f"/* Build configuration list for PBXNativeTarget \"{target}\" */; "
        f"buildPhases = (\n\t\t\t\t{phase_list},\n\t\t\t); buildRules = (); "
        f"dependencies = (); name = {target}; productName = {target}; "
        f"productReference = {uid(f'product:{target}')} /* {target}."
        f"{'app' if target != 'CharlotteLukeTests' else 'xctest'} */; "
        f"productType = \"{product_types[target]}\";")

# --- Project ---------------------------------------------------------------
target_list = ",\n\t\t\t\t".join(
    f"{uid(f'target:{t}')} /* {t} */" for t in
    ("CharlotteLuke", "CharlotteLukeMac", "CharlotteLukeTests"))
add(uid("project"), "Project object",
    "isa = PBXProject; attributes = {\n\t\t\t\tBuildIndependentTargetsInParallel = 1;\n"
    "\t\t\t\tLastUpgradeCheck = 1600;\n\t\t\t\tTargetAttributes = {\n"
    f"\t\t\t\t\t{uid('target:CharlotteLuke')} = {{ CreatedOnToolsVersion = 16.0; }};\n"
    f"\t\t\t\t\t{uid('target:CharlotteLukeMac')} = {{ CreatedOnToolsVersion = 16.0; }};\n"
    f"\t\t\t\t\t{uid('target:CharlotteLukeTests')} = {{ CreatedOnToolsVersion = 16.0; }};\n"
    "\t\t\t\t};\n\t\t\t};\n"
    f"\t\t\tbuildConfigurationList = {uid('configlist:project')} /* Build configuration list for PBXProject */;\n"
    "\t\t\tcompatibilityVersion = \"Xcode 14.0\";\n\t\t\tdevelopmentRegion = en;\n"
    "\t\t\thasScannedForEncodings = 0;\n\t\t\tknownRegions = (\n\t\t\t\ten,\n\t\t\t\tBase,\n\t\t\t);\n"
    f"\t\t\tmainGroup = {uid('group:main')};\n"
    f"\t\t\tproductRefGroup = {uid('group:Products')} /* Products */;\n"
    "\t\t\tprojectDirPath = \"\";\n\t\t\tprojectRoot = \"\";\n"
    f"\t\t\ttargets = (\n\t\t\t\t{target_list},\n\t\t\t);")

# --- Emit ------------------------------------------------------------------
out_dir = os.path.join(ROOT, "CharlotteLuke.xcodeproj")
os.makedirs(out_dir, exist_ok=True)
lines = [
    "// !$*UTF8*$!",
    "{",
    "\tarchiveVersion = 1;",
    "\tclasses = {",
    "\t};",
    "\tobjectVersion = 56;",
    "\tobjects = {",
]
for oid, comment, body in sorted(objects, key=lambda o: o[0]):
    lines.append(f"\t\t{oid} /* {comment} */ = {{{body}}};")
lines += [
    "\t};",
    f"\trootObject = {uid('project')} /* Project object */;",
    "}",
]
with open(os.path.join(out_dir, "project.pbxproj"), "w") as f:
    f.write("\n".join(lines) + "\n")
print("wrote", os.path.join(out_dir, "project.pbxproj"))

# --- Shared schemes ---------------------------------------------------------
# xcodebuild on a fresh checkout (CI included) can only see schemes
# that are shared — an unshared scheme lives in xcuserdata and is
# invisible to it. So the two schemes are generated here too, from
# the same deterministic target ids, and committed under
# xcshareddata/xcschemes. CharlotteLuke's scheme runs the unit tests;
# CharlotteLukeMac's has none (the test bundle is iOS-only).

def _buildable(target, product):
    return (
        '            <BuildableReference\n'
        '               BuildableIdentifier = "primary"\n'
        f'               BlueprintIdentifier = "{uid(f"target:{target}")}"\n'
        f'               BuildableName = "{product}"\n'
        f'               BlueprintName = "{target}"\n'
        '               ReferencedContainer = "container:CharlotteLuke.xcodeproj">\n'
        "            </BuildableReference>\n"
    )


def _entry(target, product, testing, running, profiling, archiving, analyzing):
    return (
        "         <BuildActionEntry\n"
        f'            buildForTesting = "{testing}"\n'
        f'            buildForRunning = "{running}"\n'
        f'            buildForProfiling = "{profiling}"\n'
        f'            buildForArchiving = "{archiving}"\n'
        f'            buildForAnalyzing = "{analyzing}">\n'
        + _buildable(target, product)
        + "         </BuildActionEntry>\n"
    )


def _scheme(app_target, app_product, test_target=None):
    entries = _entry(app_target, app_product, "YES", "YES", "YES", "YES", "YES")
    if test_target is not None:
        entries += _entry(test_target, "CharlotteLukeTests.xctest",
                          "YES", "NO", "NO", "NO", "NO")
    if test_target is not None:
        testables = (
            "      <Testables>\n"
            "         <TestableReference\n"
            '            skipped = "NO">\n'
            + _buildable(test_target, "CharlotteLukeTests.xctest")
            + "         </TestableReference>\n"
            "      </Testables>\n"
        )
    else:
        testables = "      <Testables>\n      </Testables>\n"
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        "<Scheme\n"
        '   LastUpgradeVersion = "1600"\n'
        '   version = "1.7">\n'
        "   <BuildAction\n"
        '      parallelizeBuildables = "YES"\n'
        '      buildImplicitDependencies = "YES">\n'
        "      <BuildActionEntries>\n"
        + entries
        + "      </BuildActionEntries>\n"
        "   </BuildAction>\n"
        "   <TestAction\n"
        '      buildConfiguration = "Debug"\n'
        '      selectedDebuggerIdentifier = "Xcode.DebuggerFoundation.Debugger.LLDB"\n'
        '      selectedLauncherIdentifier = "Xcode.DebuggerFoundation.Launcher.LLDB"\n'
        '      shouldUseLaunchSchemeArgsEnv = "YES">\n'
        + testables
        + "   </TestAction>\n"
        "   <LaunchAction\n"
        '      buildConfiguration = "Debug"\n'
        '      selectedDebuggerIdentifier = "Xcode.DebuggerFoundation.Debugger.LLDB"\n'
        '      selectedLauncherIdentifier = "Xcode.DebuggerFoundation.Launcher.LLDB"\n'
        '      launchStyle = "0"\n'
        '      useCustomWorkingDirectory = "NO"\n'
        '      ignoresPersistentStateOnLaunch = "NO"\n'
        '      debugDocumentVersioning = "YES"\n'
        '      debugServiceExtension = "internal"\n'
        '      allowLocationSimulation = "YES">\n'
        "      <BuildableProductRunnable\n"
        '         runnableDebuggingMode = "0">\n'
        + _buildable(app_target, app_product)
        + "      </BuildableProductRunnable>\n"
        "   </LaunchAction>\n"
        "   <ProfileAction\n"
        '      buildConfiguration = "Release"\n'
        '      shouldUseLaunchSchemeArgsEnv = "YES"\n'
        '      savedToolIdentifier = ""\n'
        '      useCustomWorkingDirectory = "NO"\n'
        '      debugDocumentVersioning = "YES">\n'
        "      <BuildableProductRunnable\n"
        '         runnableDebuggingMode = "0">\n'
        + _buildable(app_target, app_product)
        + "      </BuildableProductRunnable>\n"
        "   </ProfileAction>\n"
        "   <AnalyzeAction\n"
        '      buildConfiguration = "Debug">\n'
        "   </AnalyzeAction>\n"
        "   <ArchiveAction\n"
        '      buildConfiguration = "Release"\n'
        '      revealArchiveInOrganizer = "YES">\n'
        "   </ArchiveAction>\n"
        "</Scheme>\n"
    )


schemes_dir = os.path.join(out_dir, "xcshareddata", "xcschemes")
os.makedirs(schemes_dir, exist_ok=True)
for _name, _app, _product, _test in [
    ("CharlotteLuke", "CharlotteLuke", "CharlotteLuke.app", "CharlotteLukeTests"),
    ("CharlotteLukeMac", "CharlotteLukeMac", "CharlotteLukeMac.app", None),
]:
    _path = os.path.join(schemes_dir, f"{_name}.xcscheme")
    with open(_path, "w") as f:
        f.write(_scheme(_app, _product, _test))
    print("wrote", _path)
