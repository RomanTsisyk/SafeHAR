# Third-party software

SafeHAR's own code is under the licence in [LICENSE](LICENSE) (Apache License 2.0 with the Commons Clause).
The parts below keep their own licences. The Commons Clause does not apply to them.

## In the installers

| Component | Version | Licence | Use |
|---|---|---|---|
| [mitmproxy](https://mitmproxy.org) (official build, unchanged archive) | 12.3.1 | MIT, Copyright (c) 2013, Aldo Cortesi | proxy engine (`mitmdump`); the archive holds the licences of the Python runtime and libraries it contains |
| Java runtime (Eclipse Temurin, made by jpackage) | 21 | GPL-2.0 with the Classpath Exception | runs the app; licence files are in the runtime folder of the installed app |
| Kotlin standard library | 2.4.21 | Apache-2.0 | app |
| Compose Multiplatform, Skiko, Material 3 (JetBrains) | 1.12.2 / 1.9.0 | Apache-2.0 | user interface |
| kotlinx.coroutines | 1.10.2 | Apache-2.0 | app |
| kotlinx.serialization | 1.13.0 | Apache-2.0 | settings and engine messages |

## mitmproxy licence

```
Copyright (c) 2013, Aldo Cortesi. All rights reserved.

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
