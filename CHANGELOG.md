# Changelog

## [3.1.0](https://github.com/improvemess/habits/compare/v3.0.0...v3.1.0) (2026-12-02)

* open release PR dev → main automatically ([#211](https://github.com/improvemess/habits/issues/211)) ([3a0cf52](https://github.com/improvemess/habits/commit/3a0cf520758c00fb4eb48867772fe4961cb132a2))
* **release:** dev → main ([#212](https://github.com/improvemess/habits/issues/212)) ([78a8483](https://github.com/improvemess/habits/commit/78a848356037edc197f020e4beefe4d7cbc21b51))
* **release:** merge main into dev ([d3f28a0](https://github.com/improvemess/habits/commit/d3f28a0716f1e525d19f407a7e69ff633486b4ca))
* require English for everything public, translate CHANGELOG ([#151](https://github.com/improvemess/habits/issues/151)) ([1bcda76](https://github.com/improvemess/habits/commit/1bcda769962e466b16e0e11aca7e3afb2bc40516)), references [#149](https://github.com/improvemess/habits/issues/149)
* round trip of the database backup and migration chain for the new habit settings ([#205](https://github.com/improvemess/habits/issues/205)) ([78e3d77](https://github.com/improvemess/habits/commit/78e3d7715e5d762239bd25f650aefab2817086d5)), references [#175](https://github.com/improvemess/habits/issues/175) [#162](https://github.com/improvemess/habits/issues/162) [#157](https://github.com/improvemess/habits/issues/157)
* skip quality gate jobs that a change does not need ([#152](https://github.com/improvemess/habits/issues/152)) ([ebd2810](https://github.com/improvemess/habits/commit/ebd2810062c50c0cb7e7d3143956e2dceb4ce74d)), references [#131](https://github.com/improvemess/habits/issues/131)
* stop semantic-release from masking the key alias ([#149](https://github.com/improvemess/habits/issues/149)) ([e722052](https://github.com/improvemess/habits/commit/e722052e4ab23fd3d1f299a43cec0c3cdb7203dc)), closes [#151](https://github.com/improvemess/habits/issues/151)

### Features

* add "X times per year" goals ([#79](https://github.com/improvemess/habits/issues/79)) ([#155](https://github.com/improvemess/habits/issues/155)) ([30bb8da](https://github.com/improvemess/habits/commit/30bb8da2d91e72808f09b4faf67c4a9d811f3996))
* add a setting to delete all data in the app ([#68](https://github.com/improvemess/habits/issues/68)) ([#156](https://github.com/improvemess/habits/issues/156)) ([d097ef0](https://github.com/improvemess/habits/commit/d097ef04108cdf1d45e33049a7d8742462cd20b4))
* categories as real entities with a data model and migration ([#196](https://github.com/improvemess/habits/issues/196)) ([#203](https://github.com/improvemess/habits/issues/203)) ([a32d6aa](https://github.com/improvemess/habits/commit/a32d6aaf03e0b3a4c3e2ecca5b948293bc60a42a)), references [#195](https://github.com/improvemess/habits/issues/195) [#197](https://github.com/improvemess/habits/issues/197) [#198](https://github.com/improvemess/habits/issues/198) [#199](https://github.com/improvemess/habits/issues/199)
* consistent schedule wording for existing habits ([#168](https://github.com/improvemess/habits/issues/168)) ([#201](https://github.com/improvemess/habits/issues/201)) ([553f3e7](https://github.com/improvemess/habits/commit/553f3e76ae912511007ee40c9060885da99ecadf)), references [#200](https://github.com/improvemess/habits/issues/200) [#200](https://github.com/improvemess/habits/issues/200)
* create-habit steps as pages in the card design ([#169](https://github.com/improvemess/habits/issues/169)) ([#190](https://github.com/improvemess/habits/issues/190)) ([9c68472](https://github.com/improvemess/habits/commit/9c68472f931f3367f4bcdbbf4d1c7104ccf8ac1f)), references [#162](https://github.com/improvemess/habits/issues/162) [#170](https://github.com/improvemess/habits/issues/170) [#171](https://github.com/improvemess/habits/issues/171) [#60](https://github.com/improvemess/habits/issues/60) [#165](https://github.com/improvemess/habits/issues/165)
* day boundary after midnight for time-of-day habits ([#173](https://github.com/improvemess/habits/issues/173)) ([#208](https://github.com/improvemess/habits/issues/208)) ([725a956](https://github.com/improvemess/habits/commit/725a956ff00f6793507f194ec4815a745eccda7d))
* duration unit (h:mm) for measurable habits ([#167](https://github.com/improvemess/habits/issues/167)) ([#181](https://github.com/improvemess/habits/issues/181)) ([7372a32](https://github.com/improvemess/habits/commit/7372a32a018d671b0240caa907476a5fc626fb77)), closes [#162](https://github.com/improvemess/habits/issues/162)
* Häkchen an erreichten messbaren Gewohnheiten ([#47](https://github.com/improvemess/habits/issues/47)) ([#153](https://github.com/improvemess/habits/issues/153)) ([a48ec44](https://github.com/improvemess/habits/commit/a48ec4428206efe42c588040c122f7306a943818))
* interval schedules every n days, weeks or months, optionally from the last completion ([#164](https://github.com/improvemess/habits/issues/164)) ([#185](https://github.com/improvemess/habits/issues/185)) ([0d36524](https://github.com/improvemess/habits/commit/0d36524bca840a964086d325c4fd1f9c94d9d34e)), closes [#162](https://github.com/improvemess/habits/issues/162), references [#171](https://github.com/improvemess/habits/issues/171) [#174](https://github.com/improvemess/habits/issues/174) [#157](https://github.com/improvemess/habits/issues/157) [#165](https://github.com/improvemess/habits/issues/165)
* measurable habits without a target (record only) ([#166](https://github.com/improvemess/habits/issues/166)) ([#179](https://github.com/improvemess/habits/issues/179)) ([16295af](https://github.com/improvemess/habits/commit/16295af8e351e095bb94693273225211b225008e))
* measurable target on X days per week or month ([#81](https://github.com/improvemess/habits/issues/81)) ([#158](https://github.com/improvemess/habits/issues/158)) ([99662b4](https://github.com/improvemess/habits/commit/99662b4058a61205e114a1eca7c90c8ee720854d)), references [#23](https://github.com/improvemess/habits/issues/23)
* new habit editor design with grouped cards and derived habit color ([#170](https://github.com/improvemess/habits/issues/170)) ([#184](https://github.com/improvemess/habits/issues/184)) ([b6c4c49](https://github.com/improvemess/habits/commit/b6c4c492c3ad0de9aae364ba1f0d2e19c6dead01)), references [#162](https://github.com/improvemess/habits/issues/162) [#172](https://github.com/improvemess/habits/issues/172) [#169](https://github.com/improvemess/habits/issues/169) [#171](https://github.com/improvemess/habits/issues/171)
* pick categories in the editor and add habits from the list header ([#197](https://github.com/improvemess/habits/issues/197)) ([#206](https://github.com/improvemess/habits/issues/206)) ([87b7ee2](https://github.com/improvemess/habits/commit/87b7ee255c58b90a6cd640932287cd340751627c)), references [#195](https://github.com/improvemess/habits/issues/195) [#198](https://github.com/improvemess/habits/issues/198) [#196](https://github.com/improvemess/habits/issues/196) [#205](https://github.com/improvemess/habits/issues/205)
* remove the "skip days" setting and the skip option ([#154](https://github.com/improvemess/habits/issues/154)) ([9690807](https://github.com/improvemess/habits/commit/96908074579cf4da8de391a7b378352d00f1fe9f))
* restore category order and collapsed state from a database backup ([#175](https://github.com/improvemess/habits/issues/175)) ([#207](https://github.com/improvemess/habits/issues/207)) ([1a9f22c](https://github.com/improvemess/habits/commit/1a9f22c9e754c9c39f8630283e21f5e354bb9311)), references [#205](https://github.com/improvemess/habits/issues/205) [#196](https://github.com/improvemess/habits/issues/196)
* schedules x days per n weeks, months or years ([#163](https://github.com/improvemess/habits/issues/163)) ([#182](https://github.com/improvemess/habits/issues/182)) ([968a73a](https://github.com/improvemess/habits/commit/968a73ae93b341e0868e4a73bdc17c5975215faf)), closes [#162](https://github.com/improvemess/habits/issues/162), references [#167](https://github.com/improvemess/habits/issues/167)
* show days saved by a cheat day with the outlined check ([#180](https://github.com/improvemess/habits/issues/180)) ([#183](https://github.com/improvemess/habits/issues/183)) ([6d309b8](https://github.com/improvemess/habits/commit/6d309b8db19d779d935dfd46e1221f6e848d4566))
* start the editor with the color of the chosen kind ([#193](https://github.com/improvemess/habits/issues/193)) ([#204](https://github.com/improvemess/habits/issues/204)) ([cf8c93d](https://github.com/improvemess/habits/commit/cf8c93df4e067d53a7365e6916235524d8107cc7))
* store time of day for habit entries ([#160](https://github.com/improvemess/habits/issues/160)) ([#176](https://github.com/improvemess/habits/issues/176)) ([9338055](https://github.com/improvemess/habits/commit/9338055fb4027f9c1b2000aa3cc08adbcb24fb65))
* streak unit picker lists each unit once and marks the default ([#194](https://github.com/improvemess/habits/issues/194)) ([#202](https://github.com/improvemess/habits/issues/202)) ([6f660e6](https://github.com/improvemess/habits/commit/6f660e6babd3078e5b3d1ec6c4b983f52813c4db))
* time format setting for 24-hour or 12-hour times of day ([#177](https://github.com/improvemess/habits/issues/177)) ([#192](https://github.com/improvemess/habits/issues/192)) ([959605d](https://github.com/improvemess/habits/commit/959605dc7644d951fdf01db8be0995f9255f0681))
* time-of-day habits judged at the latest or at the earliest ([#165](https://github.com/improvemess/habits/issues/165)) ([#191](https://github.com/improvemess/habits/issues/191)) ([4763801](https://github.com/improvemess/habits/commit/476380173c5b7ffdf730ba71b22c73058e1d9667)), references [#162](https://github.com/improvemess/habits/issues/162) [#175](https://github.com/improvemess/habits/issues/175) [#157](https://github.com/improvemess/habits/issues/157) [#173](https://github.com/improvemess/habits/issues/173) [#174](https://github.com/improvemess/habits/issues/174)

### Bug Fixes

* Absturz der Wochentag-Auswahl nach geschlossenem Frequenz-Dialog ([#147](https://github.com/improvemess/habits/issues/147)) ([233f2e7](https://github.com/improvemess/habits/commit/233f2e7e28c5949185bc192bf50ecbf98949901a)), references [#132](https://github.com/improvemess/habits/issues/132) [#145](https://github.com/improvemess/habits/issues/145)
* add missing DateFormat import in EditHabitActivity ([#200](https://github.com/improvemess/habits/issues/200)) ([123083f](https://github.com/improvemess/habits/commit/123083f8534e1b6b8797f564dc217b8f8de50a82)), references [#192](https://github.com/improvemess/habits/issues/192)
* ignore taps on the history chart before its first draw ([#186](https://github.com/improvemess/habits/issues/186)) ([be3238c](https://github.com/improvemess/habits/commit/be3238c5326d6abcd2cefd1c00a30b30798a53e1)), references [#164](https://github.com/improvemess/habits/issues/164) [#170](https://github.com/improvemess/habits/issues/170) [#180](https://github.com/improvemess/habits/issues/180)
* no swiping beyond "today", stronger fade and divider ([#141](https://github.com/improvemess/habits/issues/141)) ([#144](https://github.com/improvemess/habits/issues/144)) ([7ba6016](https://github.com/improvemess/habits/commit/7ba601639cedda47f58ac63da57795836d647baf))
* run commands one at a time to avoid the UNIQUE constraint crash ([#188](https://github.com/improvemess/habits/issues/188)) ([#189](https://github.com/improvemess/habits/issues/189)) ([0848f04](https://github.com/improvemess/habits/commit/0848f040ea907b7a3ecde1036ab910fbd8c6c8ac))
* Zurück im „Gewohnheit anlegen“-Ablauf geht genau einen Schritt zurück ([#60](https://github.com/improvemess/habits/issues/60)) ([#142](https://github.com/improvemess/habits/issues/142)) ([d2c0a24](https://github.com/improvemess/habits/commit/d2c0a24e01e9ee004d9fceb2c7548ccad574e8cd))

## [3.0.0](https://github.com/improvemess/habits/compare/v2.27.0...v3.0.0) (2026-11-26)

### ⚠ BREAKING CHANGES

* releases as a signed release build with our own key ([#127](https://github.com/improvemess/habits/issues/127)) ([#143](https://github.com/improvemess/habits/issues/143))

* debug builds with their own package ID com.improvemess.habits.debug ([#126](https://github.com/improvemess/habits/issues/126)) ([#137](https://github.com/improvemess/habits/issues/137)) ([0b75d97](https://github.com/improvemess/habits/commit/0b75d97dbf7836e636fe7eb26ddadcee3e1146fb)), references [#127](https://github.com/improvemess/habits/issues/127)
* quality gates on main, release PR check, release process docs ([#134](https://github.com/improvemess/habits/issues/134)) ([b3c4035](https://github.com/improvemess/habits/commit/b3c4035bccdb3bc9c4c525cd745dbcc0e5cff1ea)), closes [#124](https://github.com/improvemess/habits/issues/124) [#125](https://github.com/improvemess/habits/issues/125), references [#124](https://github.com/improvemess/habits/issues/124) [#133](https://github.com/improvemess/habits/issues/133) [#125](https://github.com/improvemess/habits/issues/125)
* make the release build work with R8 ([#108](https://github.com/improvemess/habits/issues/108)) ([#132](https://github.com/improvemess/habits/issues/132)) ([9d4ce8a](https://github.com/improvemess/habits/commit/9d4ce8aeb31f96a9bfb072be5b14cc1c34ab9b87)), closes [#138](https://github.com/improvemess/habits/issues/138)
* **release:** dev → main ([#133](https://github.com/improvemess/habits/issues/133)) ([9931b41](https://github.com/improvemess/habits/commit/9931b41fb24063ed8a9814ff895d018d87749713))
* **release:** dev → main (3.0.0) ([#146](https://github.com/improvemess/habits/issues/146)) ([fc370de](https://github.com/improvemess/habits/commit/fc370de80ac43c95058ba23a090caa1cc6bec856))
* releases from main instead of dev, release commit merged back into dev ([#130](https://github.com/improvemess/habits/issues/130)) ([91a998d](https://github.com/improvemess/habits/commit/91a998d97b2b0695e6c2a53c44b49390e38f57c6)), closes [#122](https://github.com/improvemess/habits/issues/122) [#123](https://github.com/improvemess/habits/issues/123), references [#121](https://github.com/improvemess/habits/issues/121) [#102](https://github.com/improvemess/habits/issues/102) [#103](https://github.com/improvemess/habits/issues/103) [#119](https://github.com/improvemess/habits/issues/119) [#121](https://github.com/improvemess/habits/issues/121)
* mention the sharing server in the README ([#131](https://github.com/improvemess/habits/issues/131)) ([3447da9](https://github.com/improvemess/habits/commit/3447da94ec51d4bdf41e0c135ef9ff23e981287a))

### Features

* cheat days with global levels ([#20](https://github.com/improvemess/habits/issues/20)) ([#135](https://github.com/improvemess/habits/issues/135)) ([918a739](https://github.com/improvemess/habits/commit/918a739e8585eca07b3bde8f6cf2a3aa5bd54dc6))
* consistent "zz" for all days that do not affect the streak ([#101](https://github.com/improvemess/habits/issues/101)) ([#140](https://github.com/improvemess/habits/issues/140)) ([19dbbfe](https://github.com/improvemess/habits/commit/19dbbfebcd77e36dd10ecbe41f12514bdff13f50))
* smooth horizontal scrolling with edge fade in the habit list ([#80](https://github.com/improvemess/habits/issues/80)) ([#139](https://github.com/improvemess/habits/issues/139)) ([738485a](https://github.com/improvemess/habits/commit/738485ab57116ae709fed645413d18ca5c90c8c1))
* remove question marks, days before creation can be reset ([#70](https://github.com/improvemess/habits/issues/70)) ([#136](https://github.com/improvemess/habits/issues/136)) ([afa5323](https://github.com/improvemess/habits/commit/afa5323bea404ed958e807a29117a2ce9c5e7934))
* releases as a signed release build with our own key ([#127](https://github.com/improvemess/habits/issues/127)) ([#143](https://github.com/improvemess/habits/issues/143)) ([a53ec54](https://github.com/improvemess/habits/commit/a53ec5445a41366a063d98aa592c55578541d694)), closes [#106](https://github.com/improvemess/habits/issues/106), references [#132](https://github.com/improvemess/habits/issues/132) [#106](https://github.com/improvemess/habits/issues/106) [#137](https://github.com/improvemess/habits/issues/137)

### Bug Fixes

* crash when pressing "Up" on the share screen ([#138](https://github.com/improvemess/habits/issues/138)) ([058300c](https://github.com/improvemess/habits/commit/058300cdb921200aabf0e1fa9c0db0b2982ed1bd)), references [#132](https://github.com/improvemess/habits/issues/132)

## [2.27.0](https://github.com/improvemess/habits/compare/v2.26.0...v2.27.0) (2026-11-26)

* name the APK after package ID and version ([#120](https://github.com/improvemess/habits/issues/120)) ([9bad1cc](https://github.com/improvemess/habits/commit/9bad1cca30b8b096ab771944260ecb72b5e6488a)), references [#104](https://github.com/improvemess/habits/issues/104)

### Features

* own package ID com.improvemess.habits ([#104](https://github.com/improvemess/habits/issues/104)) ([#119](https://github.com/improvemess/habits/issues/119)) ([9b6463b](https://github.com/improvemess/habits/commit/9b6463b8af755a09a0e13e84a36f5fa9ad8cf7aa)), references [#107](https://github.com/improvemess/habits/issues/107) [#107](https://github.com/improvemess/habits/issues/107)
* consistent gestures for all habit types ([#76](https://github.com/improvemess/habits/issues/76)) ([#103](https://github.com/improvemess/habits/issues/103)) ([d5a8e7d](https://github.com/improvemess/habits/commit/d5a8e7d67ba795e52e010504b9973d16df6920e6))
* multiple times per day via the frequency field ([#43](https://github.com/improvemess/habits/issues/43)) ([#102](https://github.com/improvemess/habits/issues/102)) ([35298e9](https://github.com/improvemess/habits/commit/35298e9a2c77f095c5784bf4863906fe0ed27b6c))

## [2.26.0](https://github.com/oliverlorenz/uhabits/compare/v2.25.2...v2.26.0) (2026-11-26)

### Features

* fixed weekdays for habits ([#19](https://github.com/oliverlorenz/uhabits/issues/19)) ([#100](https://github.com/oliverlorenz/uhabits/issues/100)) ([70a5839](https://github.com/oliverlorenz/uhabits/commit/70a5839727011e50d36164eee7a1c80f811135de)), closes [#95](https://github.com/oliverlorenz/uhabits/issues/95)

## [2.25.2](https://github.com/oliverlorenz/uhabits/compare/v2.25.1...v2.25.2) (2026-11-26)

### Bug Fixes

* style share screen buttons in the habit color ([#99](https://github.com/oliverlorenz/uhabits/issues/99)) ([84eb56e](https://github.com/oliverlorenz/uhabits/commit/84eb56eca0947b9ffda5be3a8818876913a85425)), closes [#96](https://github.com/oliverlorenz/uhabits/issues/96), references [#363636](https://github.com/oliverlorenz/uhabits/issues/363636)

## [2.25.1](https://github.com/oliverlorenz/uhabits/compare/v2.25.0...v2.25.1) (2026-11-26)

* split instrumented tests across three emulators ([#90](https://github.com/oliverlorenz/uhabits/issues/90)) ([ebaabca](https://github.com/oliverlorenz/uhabits/commit/ebaabca2ac44140e7136be5ed1db83a7502b9171)), closes [#94](https://github.com/oliverlorenz/uhabits/issues/94)

### Bug Fixes

* show why sharing fails instead of "server unreachable" ([#98](https://github.com/oliverlorenz/uhabits/issues/98)) ([aabbd36](https://github.com/oliverlorenz/uhabits/commit/aabbd3691818984542e7d5858e6806c2795d3bc2)), references [#97](https://github.com/oliverlorenz/uhabits/issues/97)

## [2.25.0](https://github.com/oliverlorenz/uhabits/compare/v2.24.0...v2.25.0) (2026-11-25)

* run Android assemble, unit tests and lint as parallel jobs ([#89](https://github.com/oliverlorenz/uhabits/issues/89)) ([097c0ba](https://github.com/oliverlorenz/uhabits/commit/097c0ba937c68b31fdd95975bed281c6110191ea))

### Features

* share pauses with friends ([#93](https://github.com/oliverlorenz/uhabits/issues/93)) ([c563c95](https://github.com/oliverlorenz/uhabits/commit/c563c95c3e86aa71ea94336fdfdf45b880ad11a9)), closes [#84](https://github.com/oliverlorenz/uhabits/issues/84) [#36](https://github.com/oliverlorenz/uhabits/issues/36), references [#22](https://github.com/oliverlorenz/uhabits/issues/22)

## [2.24.0](https://github.com/oliverlorenz/uhabits/compare/v2.23.0...v2.24.0) (2026-11-25)

### Features

* selectable streak unit (days, weeks, months) ([#15](https://github.com/oliverlorenz/uhabits/issues/15)) ([#83](https://github.com/oliverlorenz/uhabits/issues/83)) ([fa46dca](https://github.com/oliverlorenz/uhabits/commit/fa46dca2fbe9ccf0869f123c83ed4cf0d0befbd0)), references [#20](https://github.com/oliverlorenz/uhabits/issues/20)

## [2.23.0](https://github.com/oliverlorenz/uhabits/compare/v2.22.0...v2.23.0) (2026-11-25)

### Features

* follow friends' habits in the app ([#92](https://github.com/oliverlorenz/uhabits/issues/92)) ([c038e38](https://github.com/oliverlorenz/uhabits/commit/c038e38f5cc5909d899f1c5642445f04c87dad3d)), closes [#35](https://github.com/oliverlorenz/uhabits/issues/35) [#85](https://github.com/oliverlorenz/uhabits/issues/85), references [#85](https://github.com/oliverlorenz/uhabits/issues/85) [#36](https://github.com/oliverlorenz/uhabits/issues/36) [oliverlorenz/uhabits-server#10](https://github.com/oliverlorenz/uhabits-server/issues/10)

## [2.22.0](https://github.com/oliverlorenz/uhabits/compare/v2.21.0...v2.22.0) (2026-11-25)

* run instrumented tests on an emulator ([#59](https://github.com/oliverlorenz/uhabits/issues/59)) ([7111ae3](https://github.com/oliverlorenz/uhabits/commit/7111ae38cd55a82c2ea610c659658d1c878be5e0)), closes [#58](https://github.com/oliverlorenz/uhabits/issues/58), references [#57](https://github.com/oliverlorenz/uhabits/issues/57) [#57](https://github.com/oliverlorenz/uhabits/issues/57)
* update reference images changed on purpose by [#62](https://github.com/oliverlorenz/uhabits/issues/62) and [#49](https://github.com/oliverlorenz/uhabits/issues/49) ([#88](https://github.com/oliverlorenz/uhabits/issues/88)) ([bf3a944](https://github.com/oliverlorenz/uhabits/commit/bf3a94441042f33688c65a82b11f3b2ec3eb58b7)), closes [#86](https://github.com/oliverlorenz/uhabits/issues/86) [#87](https://github.com/oliverlorenz/uhabits/issues/87), references [#58](https://github.com/oliverlorenz/uhabits/issues/58) [#59](https://github.com/oliverlorenz/uhabits/issues/59) [#85](https://github.com/oliverlorenz/uhabits/issues/85) [#67](https://github.com/oliverlorenz/uhabits/issues/67) [#72](https://github.com/oliverlorenz/uhabits/issues/72) [#85](https://github.com/oliverlorenz/uhabits/issues/85)

### Features

* follow friends' shared habits (core) ([#85](https://github.com/oliverlorenz/uhabits/issues/85)) ([499d07b](https://github.com/oliverlorenz/uhabits/commit/499d07bc32bc6d27ead7290565d6bf4af973f04d)), references [#35](https://github.com/oliverlorenz/uhabits/issues/35) [#36](https://github.com/oliverlorenz/uhabits/issues/36) [#16](https://github.com/oliverlorenz/uhabits/issues/16) [#23](https://github.com/oliverlorenz/uhabits/issues/23)

### Bug Fixes

* use uhabits.oliverlorenz.com as default sharing server ([#91](https://github.com/oliverlorenz/uhabits/issues/91)) ([deec635](https://github.com/oliverlorenz/uhabits/commit/deec635aeb91304084570eb53e3a42b76306cc93)), references [#36](https://github.com/oliverlorenz/uhabits/issues/36) [oliverlorenz/mash-inventories#12](https://github.com/oliverlorenz/mash-inventories/issues/12) [oliverlorenz/mash-playbook#838](https://github.com/oliverlorenz/mash-playbook/issues/838) [#53](https://github.com/oliverlorenz/uhabits/issues/53)

## [2.21.0](https://github.com/oliverlorenz/uhabits/compare/v2.20.0...v2.21.0) (2026-11-25)

* **release:** 2.21.0 [skip ci] ([e428e80](https://github.com/oliverlorenz/uhabits/commit/e428e8026a380085b2a22e7df0425b8a9998f4cc))

### Features

* weekly and monthly targets rolling or per calendar period ([#23](https://github.com/oliverlorenz/uhabits/issues/23)) ([#82](https://github.com/oliverlorenz/uhabits/issues/82)) ([249f292](https://github.com/oliverlorenz/uhabits/commit/249f292b1409c8c87e6533f4e8c37cd531d61c9a)), references [#81](https://github.com/oliverlorenz/uhabits/issues/81)

## [2.21.0](https://github.com/oliverlorenz/uhabits/compare/v2.20.0...v2.21.0) (2026-11-25)

### Features

* weekly and monthly targets rolling or per calendar period ([#23](https://github.com/oliverlorenz/uhabits/issues/23)) ([#82](https://github.com/oliverlorenz/uhabits/issues/82)) ([249f292](https://github.com/oliverlorenz/uhabits/commit/249f292b1409c8c87e6533f4e8c37cd531d61c9a)), references [#81](https://github.com/oliverlorenz/uhabits/issues/81)

## [2.20.0](https://github.com/oliverlorenz/uhabits/compare/v2.19.0...v2.20.0) (2026-11-25)

### Features

* default view loads 14 days, lazy loading, month and today chip in the header ([#21](https://github.com/oliverlorenz/uhabits/issues/21)) ([#77](https://github.com/oliverlorenz/uhabits/issues/77)) ([0a9c62b](https://github.com/oliverlorenz/uhabits/commit/0a9c62b9a18d81085e6377fc1fffb18a5574046c))

## [2.19.0](https://github.com/oliverlorenz/uhabits/compare/v2.18.1...v2.19.0) (2026-11-25)

### Features

* streak flame on by default ([#48](https://github.com/oliverlorenz/uhabits/issues/48)) ([#75](https://github.com/oliverlorenz/uhabits/issues/75)) ([fbc4def](https://github.com/oliverlorenz/uhabits/commit/fbc4def588fa70c3691f380b6f046fe9a8fd7247)), references [#70](https://github.com/oliverlorenz/uhabits/issues/70)

## [2.18.1](https://github.com/oliverlorenz/uhabits/compare/v2.18.0...v2.18.1) (2026-11-25)

### Bug Fixes

* open the keyboard in the number dialog right away ([#66](https://github.com/oliverlorenz/uhabits/issues/66)) ([#74](https://github.com/oliverlorenz/uhabits/issues/74)) ([02cb2e8](https://github.com/oliverlorenz/uhabits/commit/02cb2e85d7e0f5f95e6ded6745eac417836a630e))

## [2.18.0](https://github.com/oliverlorenz/uhabits/compare/v2.17.0...v2.18.0) (2026-11-25)

### Features

* removed the "at least/at most" field when creating a habit ([#63](https://github.com/oliverlorenz/uhabits/issues/63)) ([#73](https://github.com/oliverlorenz/uhabits/issues/73)) ([14ff92d](https://github.com/oliverlorenz/uhabits/commit/14ff92d982620e09ea1efa411bb2a6f8456d431f))

## [2.17.0](https://github.com/oliverlorenz/uhabits/compare/v2.16.0...v2.17.0) (2026-11-25)

### Features

* remove the question field, use the habit title instead ([#49](https://github.com/oliverlorenz/uhabits/issues/49)) ([#72](https://github.com/oliverlorenz/uhabits/issues/72)) ([759caae](https://github.com/oliverlorenz/uhabits/commit/759caae76cbe851b3197d7bca6c50568f0a3c554))

## [2.16.0](https://github.com/oliverlorenz/uhabits/compare/v2.15.1...v2.16.0) (2026-11-25)

### Features

* removed the confetti animation ([#61](https://github.com/oliverlorenz/uhabits/issues/61)) ([#71](https://github.com/oliverlorenz/uhabits/issues/71)) ([07d954c](https://github.com/oliverlorenz/uhabits/commit/07d954c96d46f94bd15bd025a8aad9b638d234a5))

## [2.15.1](https://github.com/oliverlorenz/uhabits/compare/v2.15.0...v2.15.1) (2026-11-25)

### Bug Fixes

* question marks before the creation day of a negative habit are no longer blue ([#64](https://github.com/oliverlorenz/uhabits/issues/64)) ([#69](https://github.com/oliverlorenz/uhabits/issues/69)) ([ae3d283](https://github.com/oliverlorenz/uhabits/commit/ae3d283b615ceb438c70a0c38a887b63fbce7e86)), references [#65](https://github.com/oliverlorenz/uhabits/issues/65) [#67](https://github.com/oliverlorenz/uhabits/issues/67)
* a measurable entry reset to 0 looks like an empty day ([#62](https://github.com/oliverlorenz/uhabits/issues/62)) ([#67](https://github.com/oliverlorenz/uhabits/issues/67)) ([ee10e08](https://github.com/oliverlorenz/uhabits/commit/ee10e0814f308276f11d2b4a1d837c179f48417e))

## [2.15.0](https://github.com/oliverlorenz/uhabits/compare/v2.14.0...v2.15.0) (2026-11-25)

* fix instrumented tests broken by recent features ([#57](https://github.com/oliverlorenz/uhabits/issues/57)) ([4a90b13](https://github.com/oliverlorenz/uhabits/commit/4a90b137a5244a44642f6f82b2d2aa86544b4af5)), closes [#54](https://github.com/oliverlorenz/uhabits/issues/54) [#55](https://github.com/oliverlorenz/uhabits/issues/55) [#56](https://github.com/oliverlorenz/uhabits/issues/56), references [#54](https://github.com/oliverlorenz/uhabits/issues/54) [#16](https://github.com/oliverlorenz/uhabits/issues/16) [#55](https://github.com/oliverlorenz/uhabits/issues/55) [#13](https://github.com/oliverlorenz/uhabits/issues/13) [#56](https://github.com/oliverlorenz/uhabits/issues/56)

### Features

* measurable negative habits show 0 instead of a question mark ([#64](https://github.com/oliverlorenz/uhabits/issues/64)) ([#65](https://github.com/oliverlorenz/uhabits/issues/65)) ([a0f6717](https://github.com/oliverlorenz/uhabits/commit/a0f6717629da57d9826918d6918778f12b8f8f9a))

## [2.14.0](https://github.com/oliverlorenz/uhabits/compare/v2.13.0...v2.14.0) (2026-11-24)

### Features

* share habits with friends from the habit screen ([#53](https://github.com/oliverlorenz/uhabits/issues/53)) ([b95f496](https://github.com/oliverlorenz/uhabits/commit/b95f496e93dff9423b8964207a091a06df6ae223)), closes [#34](https://github.com/oliverlorenz/uhabits/issues/34) [#45](https://github.com/oliverlorenz/uhabits/issues/45) [#36](https://github.com/oliverlorenz/uhabits/issues/36), references [#26](https://github.com/oliverlorenz/uhabits/issues/26) [#22](https://github.com/oliverlorenz/uhabits/issues/22) [#42](https://github.com/oliverlorenz/uhabits/issues/42) [#35](https://github.com/oliverlorenz/uhabits/issues/35)

## [2.13.0](https://github.com/oliverlorenz/uhabits/compare/v2.12.0...v2.13.0) (2026-11-24)

### Features

* share a habit, invite friends and stop sharing ([#45](https://github.com/oliverlorenz/uhabits/issues/45)) ([e7b3a44](https://github.com/oliverlorenz/uhabits/commit/e7b3a44e12c38604a64054f34679a12b2c9ab067)), closes [#32](https://github.com/oliverlorenz/uhabits/issues/32) [#34](https://github.com/oliverlorenz/uhabits/issues/34) [#36](https://github.com/oliverlorenz/uhabits/issues/36), references [#34](https://github.com/oliverlorenz/uhabits/issues/34) [#32](https://github.com/oliverlorenz/uhabits/issues/32) [#39](https://github.com/oliverlorenz/uhabits/issues/39)

## [2.12.0](https://github.com/oliverlorenz/uhabits/compare/v2.11.0...v2.12.0) (2026-11-24)

* rewrite README for the fork and document differences from upstream ([#46](https://github.com/oliverlorenz/uhabits/issues/46)) ([3f5ee43](https://github.com/oliverlorenz/uhabits/commit/3f5ee43dbc06505fb18c78cfb1f86f062f5061e6)), references [#44](https://github.com/oliverlorenz/uhabits/issues/44)

### Features

* negative habits (breaking a habit) with automatic checkmark and a cross on relapse ([#16](https://github.com/oliverlorenz/uhabits/issues/16)) ([#52](https://github.com/oliverlorenz/uhabits/issues/52)) ([d06c7dd](https://github.com/oliverlorenz/uhabits/commit/d06c7ddc8b590f0fc86ad18ac5651fa442e25b9d))

## [2.11.0](https://github.com/oliverlorenz/uhabits/compare/v2.10.0...v2.11.0) (2026-11-24)

### Features

* counter with selectable step size for measurable habits ([#13](https://github.com/oliverlorenz/uhabits/issues/13)) ([#50](https://github.com/oliverlorenz/uhabits/issues/50)) ([83c36b6](https://github.com/oliverlorenz/uhabits/commit/83c36b6c582b98994bd0445793e7b6f1cd5787ca)), references [#43](https://github.com/oliverlorenz/uhabits/issues/43) [#14](https://github.com/oliverlorenz/uhabits/issues/14)

## [2.10.0](https://github.com/oliverlorenz/uhabits/compare/v2.9.0...v2.10.0) (2026-11-24)

### Features

* sync shared habits in the background ([#44](https://github.com/oliverlorenz/uhabits/issues/44)) ([677d1be](https://github.com/oliverlorenz/uhabits/commit/677d1be540238e54d0890cf37ac1646d0be35784)), closes [#33](https://github.com/oliverlorenz/uhabits/issues/33) [#42](https://github.com/oliverlorenz/uhabits/issues/42) [#36](https://github.com/oliverlorenz/uhabits/issues/36), references [#42](https://github.com/oliverlorenz/uhabits/issues/42) [uhabits-server#3](https://github.com/uhabits-server/issues/3) [#7](https://github.com/oliverlorenz/uhabits/issues/7) [#34](https://github.com/oliverlorenz/uhabits/issues/34) [#40](https://github.com/oliverlorenz/uhabits/issues/40) [#34](https://github.com/oliverlorenz/uhabits/issues/34)

## [2.9.0](https://github.com/oliverlorenz/uhabits/compare/v2.8.1...v2.9.0) (2026-11-24)

### Features

* queue changes of shared habits and sync them to the server ([#42](https://github.com/oliverlorenz/uhabits/issues/42)) ([91cd48f](https://github.com/oliverlorenz/uhabits/commit/91cd48f503e0c52054ca121b3ecfe4a3be391ed6)), references [#33](https://github.com/oliverlorenz/uhabits/issues/33) [#36](https://github.com/oliverlorenz/uhabits/issues/36) [#26](https://github.com/oliverlorenz/uhabits/issues/26) [#32](https://github.com/oliverlorenz/uhabits/issues/32) [#33](https://github.com/oliverlorenz/uhabits/issues/33) [22/#25](https://github.com/oliverlorenz/uhabits/issues/25)

## [2.8.1](https://github.com/oliverlorenz/uhabits/compare/v2.8.0...v2.8.1) (2026-11-24)

### Bug Fixes

* import habit pauses from backups ([#41](https://github.com/oliverlorenz/uhabits/issues/41)) ([41b5709](https://github.com/oliverlorenz/uhabits/commit/41b57090c79467f148284f115c85c359fccbd4c8))

## [2.8.0](https://github.com/oliverlorenz/uhabits/compare/v2.7.0...v2.8.0) (2026-11-24)

### Features

* define the plaintext format of shared habit data ([#40](https://github.com/oliverlorenz/uhabits/issues/40)) ([879e15a](https://github.com/oliverlorenz/uhabits/commit/879e15ac3e16e30d0fa26b44a9e97ba30fc9bf8a)), references [#33](https://github.com/oliverlorenz/uhabits/issues/33) [#36](https://github.com/oliverlorenz/uhabits/issues/36) [#39](https://github.com/oliverlorenz/uhabits/issues/39) [#32](https://github.com/oliverlorenz/uhabits/issues/32) [#33](https://github.com/oliverlorenz/uhabits/issues/33)

## [2.7.0](https://github.com/oliverlorenz/uhabits/compare/v2.6.0...v2.7.0) (2026-11-24)

### Features

* pause habits: periods, starting today at the earliest ([#22](https://github.com/oliverlorenz/uhabits/issues/22)) ([#25](https://github.com/oliverlorenz/uhabits/issues/25)) ([94705ee](https://github.com/oliverlorenz/uhabits/commit/94705eeccca8439f2bd705a636a92a2ecbf365be))

## [2.6.0](https://github.com/oliverlorenz/uhabits/compare/v2.5.0...v2.6.0) (2026-11-24)

### Features

* encrypt shared habit data end to end ([#39](https://github.com/oliverlorenz/uhabits/issues/39)) ([1b1c281](https://github.com/oliverlorenz/uhabits/commit/1b1c281f8e7345476cf5599a5c56a96fddcdddfe)), closes [#30](https://github.com/oliverlorenz/uhabits/issues/30) [#36](https://github.com/oliverlorenz/uhabits/issues/36), references [#33](https://github.com/oliverlorenz/uhabits/issues/33) [#34](https://github.com/oliverlorenz/uhabits/issues/34)

## [2.5.0](https://github.com/oliverlorenz/uhabits/compare/v2.4.0...v2.5.0) (2026-11-24)

### Features

* publish events when habits are edited, archived or deleted ([#38](https://github.com/oliverlorenz/uhabits/issues/38)) ([be52e3b](https://github.com/oliverlorenz/uhabits/commit/be52e3bac201f27f3fd71b3887d25014d00c6b59)), closes [#31](https://github.com/oliverlorenz/uhabits/issues/31) [#36](https://github.com/oliverlorenz/uhabits/issues/36)

## [2.4.0](https://github.com/oliverlorenz/uhabits/compare/v2.3.2...v2.4.0) (2026-11-24)

* release APKs via semantic-release on merges to dev ([#18](https://github.com/oliverlorenz/uhabits/issues/18)) ([c4c9d24](https://github.com/oliverlorenz/uhabits/commit/c4c9d242411659a062abe5d5e868944a7efa737a))

### Features

* create owner and device identity for sharing habits ([#37](https://github.com/oliverlorenz/uhabits/issues/37)) ([a9b05a9](https://github.com/oliverlorenz/uhabits/commit/a9b05a9ebc829bcc72380e6c084eee3430dbd8fd)), closes [#26](https://github.com/oliverlorenz/uhabits/issues/26) [#36](https://github.com/oliverlorenz/uhabits/issues/36), references [#34](https://github.com/oliverlorenz/uhabits/issues/34)

## [Unreleased]

### Added

- Allow user to organize habits into categories (@iSoron)
- Add habit search that filters by name, question and notes (@I-Dont-Remember, #2338)
- Add archive and unarchive actions on the habit statistics page (@KyleSCraig, #2194)
- Add option to select a public folder for automatic backups via SAF (@MihanEntalpo, #2209)
- Allow adding newlines to the habit name field (@powerjungle, #2137)

### Changed

- Include categories in CSV export, and import categories from HabitBull and Tickmate data (@iSoron)
- Auto-save notes when dismissing checkmark and number dialogs (@fictiontoreality, #2261)
- Show a toast message after archiving or unarchiving habits (@iSoron, 54275020)

### Fixed

- Fix streak chart date format to be more compact (@iSoron, 07d87e4a)
- Support content URIs when sharing backup files (@iSoron, 4383b3ed)
- Fix frequency chart rendering random data in production (@TangilHossain, #2242)

### Refactoring & Testing

- Migrate uhabits-core to Kotlin multiplatform (JVM + JS) (@sgallese, @iSoron)
- Improve build.sh logging, validation, emulator lifecycle and ARM64 support (@iSoron)

## [2.3.2] -- 2026-10-17

### Fixed

- Fix widget picker dialog styling (@iSoron, #2341)
- Fix habit edit screen not being scrollable when the keyboard is shown (@iSoron, #2342)
- Fix crash when scrolling charts to dates before 1970 (@TangilHossain, #2229)
- Improve ripple effect in "pure black" dark mode and handle navigation bar insets in settings (@Vladuken, #2219)

## [2.3.1] -- 2025-08-13

### Changed

- Add notes to exported CSV files (@iSoron)

### Fixed

- Prevent some views from being obscured by system UI (@iSoron, #2171)
- Disable confetti if animations are disabled globally (@iSoron, #2170)
- Make symbols easier to distinguish in "pure black" dark mode (powerjungle, #2136)
- Trim unit labels when necessary (@hiqua, @iSoron, #2158)

## [2.3.0] -- 2025-06-23

### Added

- Add support for Android 15 and 16 (@iSoron)
- Show confetti animation (@gokulk16, @iSoron, #1743)
- Show streaks for measurable habits (@teckwarz, #2059)
- Allow user to unset measurable habits (@leontodd, @kalina559, #1899, #2109)

### Changed

- Change background widget color for habits with implicit checks (@wobbba, #1915)

### Fixed

- Fix notification when goal type is set to maximum (@manish99verma, #1931)
- Never mark "at most" habits as completed for the day (@kalina559, #2077)
- Increase minimum widget size (@iSoron, #2118)
- Improve Gradle configuration (@jimlyas, #2108)

## [2.2.0] -- 2024-01-30

### Added

- Add support for Android 14 (@iSoron, @hiqua)
- Allow user to change app language (@leondzn)

### Fixed

- Implement workaround to make notifications non-dismissible in Android 14 (@iSoron, #1872)
- Fix splash screen background color in dark mode (@SIKV, #1888)

## [2.1.3] -- 2023-08-28

### Fixed

- Use text input on Samsung devices (@iSoron, #1719)
- Prevent crash if alarm permission is revoked (@iSoron)
- Adjust widget colors (@iSoron)
- Fix bug preventing screens from updating at midnight (@iSoron)
- Fix skip button in locales that use comma instead of dot (@iSoron, #1721)

## [2.1.2] -- 2023-05-26

### Fixed

- Fix bug that caused widget to enter checkmark on wrong date (@iSoron, #1541)
- Fix widget corners on Android 12 (@iSoron)
- Fix bug that caused notes to be lost when editing a checkmark (@iSoron, #1566)
- Prevent soft keyboard from covering entry popup (@iSoron)
- Accept comma (instead of dot) in certain locales (@iSoron)

### Changed

- Remove update delay after entering a checkmark (@iSoron)

### Removed

- Remove stack widgets (@iSoron)

## [2.1.1] -- 2022-09-24

### Fixed

- Fix Tasker plugin (@iSoron, #1503)

## [2.1.0] -- 2022-09-10

### Added

- Allow user to add notes to specific dates (@vbh, #1103)
- Allow user to track "at most" numerical habits (@KristianTashkov, #1101)
- Allow user to add skips to measurable habits (@kalina559, #1319)
- Bring back custom frequencies (x times in y days) (@hiqua, #1079)
- Improve number picker (@hiqua, @iSoron, #1082, #1370)
- Add new checkmark and number picker (@iSoron, #1370)
- Allow user to import numerical habits from HabitBull (@hiqua, #1278)
- Add support for Android 13 themed icons (@cheeeeer, #1497)

### Removed

- Hide snooze button in Android 12 notifications (@hiqua, #1226)
- Remove preference to set LED lights (@iSoron)

### Changed

- Hide failed habits along with completed ones (@hiqua, #1052)
- Cycle through all checkmark states when toggling (@iSoron)
- Add delay after toggling a habit (@hiqua, @kalina559, #1147)
- Small theme improvements (@KristianTashkov, #1113)
- Left-align habit notes (@iSoron)
- Increase target SDK to 31 (@hiqua)

### Fixed

- Fix small dialog buttons (@kalina559, #1096)
- Fix invalid CSV files (@hiqua, #1177)
- Fix small issues in calendar chart (@kalina559, #1314)
- Resort habit list after edit (@hiqua, #1350)
- Fix marker scaling in frequency display (@eduebernal, #1425)
- Fix widgets not working correctly on API 33 (@iSoron, #1488)

### Refactoring & Testing

- Replace raster icons by vector assets (@kalina559)
- Remove JVM dependencies from uhabits-core module (@sgallese)
- Add various missing tests (@sgallese)
- Upgrade project dependencies (@hiqua, @sgallese)

## [2.0.3] - 2021-08-21

### Fixed

- Improve automatic checkmarks for monthly habits (@iSoron, #947)
- Fix small theme issues (@iSoron)
- Fix ANR on some Samsung phones (@iSoron, #962)
- Fix dates before the year 2000 (@iSoron, #967)
- Fix notification adding checkmarks to the wrong day (@hiqua, #969)
- Fix crashes in widgets (@hiqua, @iSoron, #907, #966, #965)
- Fix crash when moving habits (@hiqua, #968)

## [2.0.2] - 2021-05-23

### Changed

- Make checkmark widget resizable

### Fixed

- Fix crash caused by numerical habits with zero target (@iSoron, #903)
- Fix small issues with font size (@iSoron)
- Allow fractional target values (@sumanabhi, #911)
- Fix IllegalStateException in androidx.customview.view (@iSoron, #906)
- Fix crash when selecting habit frequency in some languages (@iSoron, #926)
- Fix IllegalArgumentException in RingView (@iSoron, #904)

## [2.0.1] - 2021-05-09

### Added

- Make midnight delay optional and disabled by default (@hiqua)
- Add arrows to sort menu (@iSoron)

### Removed

- Temporarily remove experimental device sync functionality. This feature will be re-added in
  Loop 2.1.

### Changed

- Make implicit checkmarks easier to read (@iSoron)
- Update and improve list of translators (@hiqua, @iSoron)

### Fixed

- Disable transparency for stacked widgets (@hiqua)
- Fix various color issues on the dark theme (@hiqua, @iSoron)
- Fix "customize notifications" on older devices (@hiqua)
- Fix snooze button in notifications when device is locked (@hiqua)
- Fix a crash when deleting habits (@engineering4good)
- Fix checkmark widget not rendering properly on some Samsung phones (@iSoron)

### Refactoring & Testing

- Finish conversion of the entire project to Kotlin (@hiqua, @iSoron, @MarKco)
- Automatically run large tests on GitHub Actions (@iSoron)
- Remove unused v21 resources (@hiqua)

## [2.0.0-alpha] - 2020-11-29

### Added

- Track numeric habits (@iSoron, @namnl)
- Skip days without breaking streak (@KristianTashkov)
- Sort habits by status (@hiqua)
- Sort habits in reverse order (@iSoron)
- Add notes to habits (@recheej)
- Improve readability of charts (@chennemann)
- Delay new day until 3am (@KristianTashkov)
- Export backups daily (@iSoron)

### Removed

- Drop support to devices older than Android 6.0 (API 23)

### Fixed

- Reset chart offset when switching scale (@alxmjo)
- Don't show reminders from archived habits (@KristianTashkov)
- Lapses on non-daily habits decrease the score too much (@iSoron)
- Update widgets at midnight (@KristianTashkov)

### Refactoring

- Convert files to Kotlin (@olegivo)

## [1.8.12] - 2021-01-30

- Fix bug that caused incorrect check marks to show after scrolling (#713)
- Fix issue preventing widgets from updating at midnight (#680)

## [1.8.11] - 2020-12-29

- Fix theme issues on Xiaomi phones

## [1.8.10] - 2020-11-26

- Update translations

## [1.8.9] - 2020-11-18

- Manage exceptions when activities don't exist to handle intents (#181)
- MemoryHabitList: Inherit parent's order (#598)
- Remove notification groups; revert to default system behavior
- Remove SyncManager and Internet permission

## [1.8.8] - 2020-06-21

- Make small changes to the habit scheduling algorithm, so that "1 time every x days" habits work
  more predictably.
- Fix crash when saving habit

## [1.8.0] - 2020-01-01

- New bar chart showing number of repetitions performed in each week, month, quarter or year.
- Improved calculation of streaks for non-daily habits: performing habits on irregular weekdays will
  no longer break your streak.
- Many more colors to choose from (now 20 in total).
- Ability to customize how transparent the widgets are on your home screen.
- Ability to customize the first day of the week.
- Yes/No buttons on notifications, instead of just "Check".
- Automatic dark theme according to phone settings (Android 10).
- Smaller APK and backup files.
- Many other internal code changes improving performance and stability.

## [1.7.11] - 2019-08-10

- Fix bug that produced corrupted CSV files in some countries

## [1.7.10] - 2019-06-15

- Fix bug that prevented some devices from showing notifications.
- Update targetSdk to Android Pie (API level 28)

## [1.7.8] - 2018-04-21

- Add support for adaptive icons (Oreo)
- Add support for notification channels (Oreo)
- Update translations

## [1.7.7] - 2017-09-30

- Fix bug that caused reminders to show repeatedly on DST changes

## [1.7.6] - 2017-07-18

- Fix bug that caused widgets not to render sometimes
- Fix other minor bugs
- Update translations

## [1.7.3] - 2017-05-30

- Improve performance of 'sort by score'
- Other minor bug fixes

## [1.7.2] - 2017-05-27

- Fix crash at startup

## [1.7.1] - 2017-05-21

- Fix crash (BadParcelableException)
- Fix layout for RTL languages such as Arabic
- Automatically detect and reject invalid database files
- Add Hebrew translation

## [1.7.0] - 2017-03-31

- Sort habits automatically
- Allow swiping the header to see previous days
- Import backups directly from Google Drive or Dropbox
- Refresh data automatically at midnight
- Other minor bug fixes and enhancements

## [1.6.2] - 2016-10-13

- Fix crash on Android 4.1

## [1.6.1] - 2016-10-10

- Fix a crash at startup when database is corrupted

## [1.6.0] - 2016-10-10

- Add option to make notifications sticky
- Add option to hide completed habits
- Display total number of repetitions for each habit
- Pebble integration: check/snooze habits from the watch
- Tasker/Locale integration: allow third-party apps to add checkmarks
- Export an unified CSV file, with checkmarks for all the habits
- Increase width of name column according to screen size
- Stop showing reminders for archived habits
- Add Danish, Dutch, Greek, Hindi and Portuguese (PT) translations
- Other minor fixes and enhancements

## [1.5.6] - 2016-06-19

- Fix bug that prevented checkmark widget from working

## [1.5.5] - 2016-06-19

- Fix bug that prevented check button on notification to work sometimes
- Fix bug that caused back button to apparently erase some checkmarks
- Complete French translation
- Add Croatian and Slovenian translations

## [1.5.4] - 2016-05-29

- Fix crash upon opening settings screen in some phones
- Fix missing folders in CSV archive
- Add Serbian translation

## [1.5.3] - 2016-05-22

- Complete Arabic and Czech translations
- Fix crash at startup
- Fix checkmark widget on custom launchers

## [1.5.2] - 2016-05-19

- Fix missing attachment on bug reports
- Fix bug that prevents some widgets from rendering
- Complete Japanese translation

## [1.5.1] - 2016-05-17

- Fix build on F-Droid

## [1.5.0] - 2016-05-15

- Add night mode, with AMOLED support
- Backport material design to older devices
- Display more information on statistics screen
- Display score on main screen and checkmark widget
- Make widgets react immediately to touch
- Reschedule reminders after reboot
- Pick first day of the week according to country
- Add option to reverse order of days on main screen
- Add option to change notification sounds
- Add Catalan, Indonesian, Turkish, Ukrainian translations
- Switch between Simplified/Traditional Chinese according to country

## [1.4.1] - 2016-04-09

- Show error message on widgets, instead of crashing
- Complete French translation
- Minor fixes to other translations

## [1.4.0] - 2016-04-07

- Ability to import data from third-party apps
- Ability to save and restore full database backup
- Show more information on streak chart
- Simplify interface for creating habits
- Add link to Frequently Asked Questions (FAQ)
- Reduce app loading time and lag on widgets
- Generate bug reports on crash and from settings screen
- Disable vibration according to phone settings
- Add Czech translation
- Fix wrong month names for some languages

## [1.3.3] - 2016-03-20

- Add Spanish and Korean translations
- Make small corrections to other translations
- Fix incorrect date in history calendar

## [1.3.2] - 2016-03-18

- Add Arabic, Italian, Polish, Russian and Swedish translations
- Minor fixes to German and French translations
- Minor bug fixes

## [1.3.1] - 2016-03-15

- Fixes crash on devices with large screen, such as the Nexus 10
- Fixes crash when clicking widgets and reminders of deleted habits
- Other minor bug fixes

## [1.3.0] - 2016-03-12

- New frequency plot: view total repetitions per day of week
- New history editor: put checkmarks in the past
- Add German, French and Japanese translations
- Add about screen, with credits to all contributors
- Fix small bug that prevented habit from being reordered
- Fix small bug caused by rotating the device

## [1.2.0] - 2016-03-04

- Ability to export habit data as CSV
- Widgets (checkmark, history, score and streaks)
- More natural scrolling on data views (fling)
- Minor UI improvements on pre-Lollipop devices
- Fix crash on Samsung Galaxy TabS 8.4
- Other minor bug fixes

## [1.1.1] - 2016-02-24

- Show reminder only on chosen days of the week
- Rearrange habits by long-pressing then dragging
- Select and modify multiple habits simultaneously
- 12/24 hour format according to phone preferences
- Permanently delete habits
- Usage hints during startup
- Translation to Brazilian Portuguese and Chinese
- Other minor fixes

## [1.0.0] - 2016-02-19

- Initial release
