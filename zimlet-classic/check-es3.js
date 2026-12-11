'use strict';
// Usage: node zimlet-classic/check-es3.js <file>...   (needs acorn 8 on NODE_PATH)
//
// Zimbra compiles Classic zimlet JS with a Rhino-based tool that only accepts
// ES3; one syntax error there breaks every zimlet of the user. The acorn
// command line accepts reserved words such as `class` as property names in
// ES3 mode (`{ class: 1 }`, `o.class`), which that tool rejects, so the check
// uses the API with allowReserved "never".
const acorn = require('acorn');
const fs = require('fs');

let failed = false;
for (const file of process.argv.slice(2)) {
    try {
        acorn.parse(fs.readFileSync(file, 'utf8'), { ecmaVersion: 3, allowReserved: 'never' });
        console.log('ES3 ok: ' + file);
    } catch (e) {
        console.error('not ES3: ' + file + ': ' + e.message);
        failed = true;
    }
}
process.exitCode = failed ? 1 : 0;
