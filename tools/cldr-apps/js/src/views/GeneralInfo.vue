<template>
  <div>
    <div class="warnText" v-if="localeSpecialNote" v-html="localeSpecialNote" />
    <div class="warnText" v-if="encompassed">
      CLDR does not distinguish between a BCP47 ”macrolanguage” code 
      <span class="isocode">{{ currentLanguage }}</span> and the primary
      “encompassed” language code
      <span class="isocode">{{ encompassed }}</span> ({{ encompassed_name }})
       in accessing locale data. See <a
        href="https://cldr.unicode.org/index/cldr-spec/picking-the-right-language-code#macrolanguages"
        >Macrolanguages</a>. 
    </div>
    <div class="warnText" v-if="betaNote" v-html="betaNote" />
    <p class="special_general" v-if="specialGeneral" v-html="specialGeneral" />
    <button
      @click="insertDashboard"
      class="cldr-nav-btn btn-primary open-dash"
      type="button"
      v-if="dashButtonShouldBeVisible()"
    >
      Open Dashboard
    </button>

    <!-- <cldr-overall-errors /> -->
  </div>
</template>

<script>
import * as cldrDashContext from "../esm/cldrDashContext.mjs";
import * as cldrLoad from "../esm/cldrLoad.mjs";
import * as cldrStatus from "../esm/cldrStatus.mjs";
import * as cldrText from "../esm/cldrText.mjs";

export default {
  data() {
    return {
      localeSpecialNote: null,
      betaNote: null,
      specialGeneral: null,
      encompassed: null,
      encompassed_name: null,
    };
  },

  computed: {
    currentLanguage() {
      return cldrStatus.getCurrentLocale().split("_")[0];
    },
  },

  mounted() {
    const locmap = cldrLoad.getTheLocaleMap();
    const bund = locmap.getLocaleInfo(cldrStatus.getCurrentLocale());
    let msg = cldrLoad.localeSpecialNote(bund, false);
    if (msg) {
      msg = locmap.linkify(msg);
      this.localeSpecialNote = msg;
    } else {
      this.localeSpecialNote = null;
    }
    this.encompassed = bund.encompassed;
    this.encompassed_name = bund.encompassed_name;

    // setup beta note
    if (cldrStatus.getIsPhaseBeta()) {
      this.betaNote = cldrText.sub("beta_msg", {
        info: bund,
        locale: cldrStatus.getCurrentLocale(),
        msg: msg,
      });
    } else {
      this.betaNote = null;
    }

    this.specialGeneral = cldrText.get("generalSpecialGuidance");

    if (cldrDashContext.shouldBeShown()) {
      cldrDashContext.insert();
    }
  },

  methods: {
    dashButtonShouldBeVisible() {
      return !cldrDashContext.isVisible();
    },

    insertDashboard() {
      cldrDashContext.insert();
    },
  },
};
</script>

<style>
.isocode {
  font: bold small "Courier New", Courier, mono;
  font-weight: bold;
}

button.open-dash {
  float: right;
}

p.special_general {
  margin: 1em;
  padding: 1em;
  border: 2px solid gray;
}
</style>
