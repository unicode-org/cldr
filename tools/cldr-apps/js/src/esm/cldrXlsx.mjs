import * as XLSX from "xlsx";
/**
 * Add a comment to an XLSX sheet
 * @param {WorkSheet} ws sheet
 * @param {String|Object} where reference to comment location, such as C1  or {r:1, c:1}
 * @param {String} t Text to push
 */
function pushComment(ws, where, t) {
  if (typeof where === "object") {
    where = XLSX.utils.encode_cell(where);
  }
  ws[where].c = ws[where].c || [];
  ws[where].c.hidden = true;
  ws[where].c.push({ a: "SurveyTool", t });
}

/**
 *
 * @param {String} locale locale for the links
 * @param {String} strid xpath hash
 * @param {String?} page optional page
 */
function getSurveyUrl(locale, strid, page) {
  return `https://st.unicode.org/cldr-apps/v#/${locale}/${page || ""}/${strid}`;
}

/**
 * Given an ArrayOfObjects, try to calculate the headers.
 * That is, if the aoo is `[{a:1,b:4,c:3},{b:1,d:8}]`
 * will return `['a','b','c','d']` suitable for a header row.
 * @param aoo array of objects
 * @return array of strings for the header, in sorted order
 */
function autoHeadersFromArray(aoo) {
  const headerSet = new Set();
  aoo.forEach((r) =>
    Object.keys(r).forEach((c) => {
      if (c) headerSet.add(c);
    })
  );
  let headers = Array.from(headerSet);
  headers.sort();
  return headers;
}

/**
 * Given a header, an array of objects, turn it into an array of arrays,
 * suitable for the XLSX routines, including a header row
 * @param headers headers such as from autoHeadersFromArray()
 * @param aoo array of objects, without header
 * @param fn optional function for string-izing the aoo.
 * It receives parameters:
 * - value for the value in question,
 * - header for the name of the header of this value
 * - row with the entire row
 * @return array-of-arrays
 */
function autoRowsFromArray(headers, aoo, fn) {
  if (!fn) {
    // default
    fn = (value, header, row) => v || "";
  }
  const out = aoo.map((r) => headers.map((c) => fn(r[c], c, r)));
  return out;
}

export { getSurveyUrl, pushComment, autoHeadersFromArray, autoRowsFromArray };
