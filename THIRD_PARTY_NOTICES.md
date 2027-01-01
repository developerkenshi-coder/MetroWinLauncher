# Third party notices

## Selawik (fonts)

`app/src/main/res/font/selawik_*.ttf` are Selawik Light, Regular and Semibold (`selawkl.ttf`, `selawk.ttf`, `selawksb.ttf` of release 1.01 of
https://github.com/microsoft/Selawik), unmodified, copyright 2015 Microsoft Corporation, used under the SIL Open Font License 1.1. The license
text, with the reserved font name, is in [`licenses/Selawik-OFL-1.1.txt`](licenses/Selawik-OFL-1.1.txt).

It stands in for Segoe WP, the Windows Phone typeface, which is proprietary and cannot be bundled: Selawik has the metrics of Segoe UI, its successor.

## Fonts the user can choose

`app/src/main/res/font/font_*.ttf` are variable fonts from the Google Fonts collection, unmodified, used under the
SIL Open Font License 1.1 (text in [`licenses/OFL-1.1.txt`](licenses/OFL-1.1.txt)), each with the copyright of its authors:

- Quicksand, copyright 2011 The Quicksand Project Authors
- Dosis, copyright 2011 The Dosis Project Authors
- Karla, copyright 2019 The Karla Project Authors
- Lexend, copyright 2018 The Lexend Project Authors
- Josefin Sans, copyright 2010 The Josefin Sans Project Authors
- Comfortaa, copyright 2011 The Comfortaa Project Authors
- Oswald, copyright 2016 The Oswald Project Authors
- Nunito, copyright 2014 The Nunito Project Authors
- Raleway, copyright 2010 The Raleway Project Authors
- Exo 2, copyright 2013 The Exo 2 Project Authors
- Manrope, copyright 2018 The Manrope Project Authors
- Outfit, copyright 2021 The Outfit Project Authors
- Urbanist, copyright 2021 The Urbanist Project Authors
- Jost, copyright 2020 The Jost Project Authors
- Figtree, copyright 2022 The Figtree Project Authors
- Space Grotesk, copyright 2020 The Space Grotesk Project Authors
- Sora, copyright 2019 The Sora Project Authors
- Lora, copyright 2011 The Lora Project Authors
- JetBrains Mono, copyright 2020 The JetBrains Mono Project Authors
- Mulish, copyright 2016 The Mulish Project Authors

## Material Design icons (Phone glyph)

The handset path used for the Phone glyph in `ui/components/Glyphs.kt` is the Material Design "call" icon,
copyright Google LLC, licensed under the Apache License 2.0 (<https://www.apache.org/licenses/LICENSE-2.0>).
Every other glyph is drawn by this project.

## Shizuku API

The app links `dev.rikka.shizuku:api` and `dev.rikka.shizuku:provider` (version 13.1.5, <https://github.com/RikkaApps/Shizuku-API>), which let it talk to
the Shizuku service when the user has started it. They are used under the MIT License:

> MIT License
>
> Copyright (c) 2021 RikkaW
>
> Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal
> in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
> copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
>
> The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
>
> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
> FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
> LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
> SOFTWARE.

## RNNoise (video editor: voice against background noise)

BSD 3-clause, built from source (`app/src/main/cpp/rnnoise`, tag v0.1.1 of https://github.com/xiph/rnnoise). Full text: `app/src/main/cpp/rnnoise/COPYING`.

> Copyright (c) 2017, Mozilla
> Copyright (c) 2007-2017, Jean-Marc Valin
> Copyright (c) 2005-2017, Xiph.Org Foundation
> Copyright (c) 2003-2004, Mark Borgerding
>
> Redistribution and use in source and binary forms, with or without
> modification, are permitted provided that the following conditions
> are met:
>
> - Redistributions of source code must retain the above copyright
> notice, this list of conditions and the following disclaimer.
>
> - Redistributions in binary form must reproduce the above copyright
> notice, this list of conditions and the following disclaimer in the
> documentation and/or other materials provided with the distribution.
>
> - Neither the name of the Xiph.Org Foundation nor the names of its
> contributors may be used to endorse or promote products derived from
> this software without specific prior written permission.
>
> THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
> ``AS IS'' AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
> LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
> A PARTICULAR PURPOSE ARE DISCLAIMED.  IN NO EVENT SHALL THE FOUNDATION
> OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
> SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
> LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
> DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
> THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
> (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
> OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

## AndroidX Media3 (video editor: cutting, effects and export)

Apache License 2.0, from Google Maven (`androidx.media3:media3-transformer`, `-effect`, `-exoplayer`, `-common` 1.11.1 and what they pull in).
