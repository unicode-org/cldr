<template>
  <article>
    <h2>Look Up</h2>

    <a-collapse v-model:activeKey="activeKey" accordion>
      <a-collapse-panel key="xpath" header="XPath Calculator">
        <p class="helpHtml">
          <em>Instructions:</em> Enter an XPath, such as
          <kbd
            >//ldml/localeDisplayNames/localeDisplayPattern/localeSeparator</kbd
          >
          into the "XPath string" field, or, enter a hex or decimal XPath id,
          such as
          <kbd>1d142c4be7841aa7</kbd> or <kbd>15305</kbd> into the corresponding
          field. Then press the <kbd>Tab</kbd> key. The other fields will be
          filled in.
        </p>
        <label for="str">XPath string: </label
        ><input id="str" v-model="str" v-on:change="lookupPath" size="160" />
        <br />
        <label for="hex">XPath hex id: </label
        ><input id="hex" v-model="hex" v-on:change="lookupPath" size="32" />
        <br />
        <label for="dec">XPath decimal id: </label
        ><input id="dec" v-model="dec" v-on:change="lookupPath" size="8" />
        <div id="xpathStatus">
          {{ xpathStatus }}
        </div>
      </a-collapse-panel>
      <a-collapse-panel key="localeLookup" header="Locale lookup">
        <p class="helpHtml">
          <em>Instructions:</em> Enter one or more locale codes, such as
          <kbd>jgo</kbd> or <kbd>eng ii tlh</kbd>, and press the
          <em>Search</em> button. A list of matching locales will be shown.
        </p>

        <a-input
          id="loc_lookup"
          size="40"
          v-model:value="localeLookupLocs"
          placeholder="eng ii tlh"
        />

        <a-button v-if="localeLookupLocs" type="primary" @click="onLocaleLookup"
          >Search</a-button
        >

        <a-spin v-if="localeLookupLoading" />

        <!--

        [
  {
    "autonym": "eʋegbe",
    "bcp47": "ee",
    "cldrLocale": "ee",
    "coverage": "basic",
    "haveData": "common",
    "maximalLocale": "ee-Latn-GH",
    "original": "ee",
    "purview": "TC"
  },
  {
    "autonym": "English",
    "bcp47": "en",
    "cldrLocale": "en",
    "coverage": "modern",
    "haveData": "common",
    "maximalLocale": "en-Latn-US",
    "original": "en",
    "purview": "readonly"
  },
  {
    "autonym": "ꆈꌠꉙ",
    "bcp47": "ii",
    "cldrLocale": "ii",
    "coverage": "basic",
    "haveData": "common",
    "maximalLocale": "ii-Yiii-CN",
    "orgs": [
      "Adobe"
    ],
    "original": "ii",
    "purview": "DDL"
  },
  {
    "englishName": "Multiple languages",
    "localeNote": "not found",
    "original": "mul"
  },
  {
    "englishName": "oo",
    "localeNote": "not found",
    "original": "oo"
  },
  {
    "autonym": "und",
    "bcp47": "und",
    "cldrLocale": "root",
    "coverage": "modern",
    "haveData": "common",
    "maximalLocale": "en-Latn-US",
    "original": "root",
    "purview": "readonly"
  },
  {
    "autonym": "Ikinyarwanda",
    "bcp47": "rw",
    "cldrLocale": "rw",
    "coverage": "basic",
    "haveData": "common",
    "maximalLocale": "rw-Latn-RW",
    "original": "rw",
    "purview": "TC"
  },
  {
    "bcp47": "und",
    "cldrLocale": "",
    "localeNote": "aliased",
    "maximalLocale": "en-Latn-US",
    "original": "und",
    "purview": "readonly"
  },
  {
    "englishName": "uu",
    "localeNote": "not found",
    "original": "uu"
  }
]
          -->

        <template v-if="localeLookupResults">
          <DynamicScroller
            class="scroller"
            listClass="localeLookupList"
            itemClass="localeLookupItem"
            :items="localeLookupResults"
            key-field="original"
            :min-item-size="54"
            ref="lookupScrollerRef"
          >
            <template #default="{ item, index, active }">
              <DynamicScrollerItem
                :item="item"
                :active="active"
                :size-dependencies="[item.orgs]"
                :data-index="index"
              >
                <div class="original codeBox" title="your original locale id">
                  {{ item.original }}
                </div>
                <div class="localeInfo">
                  <ul>
                    <li v-if="item.autonym && item.autonym !== item.original">
                      <cldr-value :lang="item.bcp47">{{
                        item.autonym
                      }}</cldr-value>
                    </li>
                    <li
                      v-if="
                        item.englishName &&
                        item.englishName !== item.original &&
                        item.englishName !== item.autonym
                      "
                    >
                      <i>{{ item.englishName }}</i> (in English)
                    </li>
                    <li
                      v-if="
                        item.cldrLocale && item.cldrLocale !== item.original
                      "
                    >
                      <a-tag color="processing"
                        ><span class="codeBlip">{{ item.cldrLocale }}</span> in
                        CLDR</a-tag
                      >
                    </li>
                    <li
                      v-if="
                        item.bcp47 &&
                        item.bcp47 !== item.original &&
                        item.bcp47 !== item.cldrLocale
                      "
                    >
                      <span class="codeBlip">{{ item.bcp47 }}</span> in BCP47
                    </li>
                    <li v-if="!item.haveData">
                      <a-tag color="error">
                        <template #icon>
                          <icon-close-circle-outlined />
                        </template>
                        Not in CLDR.
                      </a-tag>
                    </li>
                    <li v-else-if="item.haveData === 'common'">
                      <a
                        v-if="item.cldrLocale"
                        :href="'/cldr-apps/#/' + item.cldrLocale"
                        target="_blank"
                      >
                        <a-tag color="success">
                          <template #icon>
                            <icon-check-circle-outlined />
                          </template>
                          Common Data
                        </a-tag>
                      </a>
                      <i v-else> CLDR Common data (missing link) </i>
                    </li>
                    <li v-else-if="item.haveData == 'exemplars'">
                      <a-tag color="warning">
                        <template #icon>
                          <icon-exclamation-circle-outlined />
                        </template>
                        exemplars-only
                      </a-tag>
                    </li>
                    <li
                      v-if="item.localeNote && item.localeNote !== 'not found'"
                    >
                      <a-tag color="warning">{{ item.localeNote }}</a-tag>
                    </li>
                  </ul>
                </div>
                <div class="coverageInfo">
                  <ul>
                    <li title="Coverage" v-if="item.coverage">
                      <a-tag color="success">{{ item.coverage }}</a-tag>
                    </li>
                    <li v-else-if="item.haveData === 'common'">
                      <a-tag color="error">
                        <template #icon>
                          <icon-clock-circle-outlined />
                        </template>

                        below basic</a-tag
                      >
                    </li>
                    <li v-if="item.purview">
                      <a-tag v-if="item.purview == 'TC'" color="pink">
                        {{ item.purview }}
                      </a-tag>
                      <a-tag v-else-if="item.purview == 'DDL'" color="cyan">
                        {{ item.purview }}
                      </a-tag>
                      <a-tag v-else color="default">
                        <template #icon>
                          <icon-minus-circle-outlined />
                        </template>
                        {{ item.purview }} </a-tag
                      ><br />
                      <a-tag v-for="org of item.orgs">
                        <i class="glyphicon glyphicon-user" />
                        <i class="glyphicon glyphicon-user" />
                        <span title="Organization (Locales.txt)">
                          {{ org }}
                        </span>
                      </a-tag>
                    </li>
                  </ul>
                </div>
              </DynamicScrollerItem>
            </template>
          </DynamicScroller>
          <a-button @click="onLocaleDownload">Download…</a-button>
        </template>
      </a-collapse-panel>
      <a-collapse-panel v-if="enableWhatis" key="whatis" header="What Is…">
        <p class="helpHtml">
          <em>Instructions:</em> Enter a code or a portion of a name in the
          "What is" field, such as <kbd>jgo</kbd> or <kbd>English</kbd>, and
          press the <kbd>Tab</kbd> key. A list of matching codes will be shown.
        </p>
        <label for="whatis">What is: </label>
        <input id="whatis" v-model="whatis" v-on:change="lookupWhatis" />
        <label for="loc">Base Locale: </label>
        <input id="loc" name="loc" v-model="baseLocale" />
        <div id="whatisAnswer">{{ whatisAnswer }}</div>
        <div v-if="whatisResults">
          <h3 v-if="whatisResults.xpath">
            Results for <kbd>{{ whatisResults.q }}</kbd>
          </h3>
          <h4 v-if="whatisResults.xpath && whatisResults.xpath.length">
            XPATH search String match '{{ whatisResults.q }}' ('{{
              whatisResults.q2
            }}')
          </h4>
          <p
            v-if="whatisResults.xpath && whatisResults.xpath.length"
            v-for="x in whatisResults.xpath"
          >
            {{ x.loc - x.name }}
            <span v-for="m in x.matches">{{ m.path }} - {{ m.value }}</span
            ><br />
          </p>
          <h4 v-if="whatisResults.exact">Code or Data Exact Matches</h4>
          <h4 v-if="whatisResults.full">Full Text Matches</h4>
        </div>
      </a-collapse-panel>
    </a-collapse>
  </article>
</template>

<script>
import * as cldrAjax from "../esm/cldrAjax.mjs";
import * as cldrClient from "../esm/cldrClient.mjs";
import * as cldrXlsx from "../esm/cldrXlsx.mjs";
import * as XLSX from "xlsx";

export default {
  data() {
    return {
      baseLocale: "en_US",
      activeKey: "xpath",
      dec: "",
      hex: "",
      str: "",
      whatis: "",
      whatisAnswer: "",
      xpathStatus: "",
      isModern: true,
      whatisResults: null,
      localeLookupLocs: "",
      localeLookupLoading: false,
      localeLookupResults: null,
      /* "What is" is temporarily disabled, pending solutions to problems with back end
         https://unicode-org.atlassian.net/browse/CLDR-15059 */
      enableWhatis: false,
    };
  },

  methods: {
    /**
     * Look up the entered xpath string, hex code, or decimal code
     */
    lookupPath(event) {
      const el = event.target;
      const from = el.id; // str, hex, or dec
      const v = el.value;
      if (v.length == 0) {
        return;
      }
      this.xpathStatus = "Looking up " + from + " " + v + "...";
      const xhrArgs = {
        url: this.getLookupPathAjaxUrl(from, v),
        postData: from === "str" ? { str: v } : null,
        handleAs: "json",
        load: this.pathLoadHandler,
        error: (err) => this.reportErr(err),
      };
      cldrAjax.sendXhr(xhrArgs);
    },

    pathLoadHandler(json) {
      if (json.err) {
        this.reportErr(json.message || null);
      } else {
        this.str = json.xpath;
        this.hex = json.hexId;
        this.dec = json.decimalId;
        this.xpathStatus = "✅";
      }
    },

    reportErr(msg) {
      if (!msg || msg.includes("404")) {
        msg = "Not Found";
      }
      this.xpathStatus = "❌  " + msg;
    },

    /**
     * Look up the entered "What is" string
     */
    lookupWhatis() {
      if (!this.whatis) {
        this.whatisAnswer = "";
        return;
      }
      this.whatisAnswer = "Looking up " + this.whatis + "...";
      this.whatisResults = null;
      const xhrArgs = {
        url: this.getWhatisAjaxUrl(),
        // TODO: the back end should return json, not text (html)
        handleAs: this.isModern ? "json" : "text",
        load: this.whatisLoadHandler,
        error: (err) => (this.whatisAnswer = "Error: " + err),
      };
      cldrAjax.sendXhr(xhrArgs);
    },

    whatisLoadHandler(data) {
      if (!this.isModern) {
        this.whatisAnswer = data;
        return;
      }
      const json = data;
      if (json.err) {
        this.whatisAnswer = "Error: " + json.err;
        return;
      }
      this.whatisResults = json;
    },

    getLookupPathAjaxUrl(from, v) {
      if (from === "str") {
        // request will be post; v will be in body
        return cldrAjax.makeApiUrl("xpath/" + from, null);
      } else {
        // request will be get
        return cldrAjax.makeApiUrl("xpath/" + from + "/" + v, null);
      }
    },

    getWhatisAjaxUrl() {
      const p = new URLSearchParams();
      p.append("q", this.whatis);
      p.append("loc", this.baseLocale);
      return cldrAjax.makeApiUrl("whatis", p);
    },

    async onLocaleLookup() {
      this.localeLookupResults = null;
      this.localeLookupLoading = true;
      try {
        const client = await cldrClient.getClient();
        const resp = await client.apis.locales.lookup({
          locs: this.localeLookupLocs,
        });
        this.localeLookupResults = await resp.obj;
      } catch (e) {
        this.localeLookupResults = null;
      }
      this.localeLookupLoading = false;
    },

    onLocaleDownload() {
      // TODO CLDR-19940 move this to a .mjs
      if (this.localeLookupResults) doLocaleDownload(this.localeLookupResults);
    },
  },

  computed: {
    console: () => console,
  },
};

function doLocaleDownload(localeLookupResults) {
  // TODO CLDR-19940 move this to a .mjs
  const wb = XLSX.utils.book_new();

  const HEADERS = cldrXlsx.autoHeadersFromArray(localeLookupResults);

  const ws_data = [
    [...HEADERS],
    ...cldrXlsx.autoRowsFromArray(HEADERS, localeLookupResults, (v, h, r) => {
      if (!v) return "";
      // for orgs, use a literal value on the string return
      if (h === "orgs" && r.purview === "TC") return "TC";
      if (h === "orgs" && v) return { t: "s", v: v.join(", ") };
      // might as well quote everything else too
      return { t: "s", v };
    }),
  ];

  const ws = XLSX.utils.aoa_to_sheet(ws_data);

  const ws_name = "LocaleLookups";
  XLSX.utils.book_append_sheet(wb, ws, ws_name);
  XLSX.writeFile(wb, `${ws_name}.xlsx`);
}
</script>

<style scoped>
#whatis {
  font-size: x-large;
}

.helpHtml {
  margin: 1em;
}

.scroller {
  height: 100%;
  /* overflow: hidden; */
}

.localeLookupList {
  display: block;
}

.localeLookupItem {
  display: table-row;
}

.localeLookupItem > div {
  display: flex;
  border-top: 2px solid gray;
}

.localeLookupItem > div > div {
  vertical-align: bottom;
}

.codeBox,
.codeBlip {
  font-family: "Courier New", Courier, monospace;
}

.localeInfo .coverageInfo {
  display: table-cell;
  width: 6em;
}

span.codeBlip {
  width: 6em;
}

.original {
  font-size: x-large;
  font-weight: bold;
  width: 8em;
  background-color: lightgray;
  text-align: center;
}
</style>
