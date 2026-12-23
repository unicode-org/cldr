<template>
  <!-- If use a-button instead of button, form positioning fails -->
  <button class="plus" type="button" @click="showModal">
    ✚
    <!-- U+271A HEAVY GREEK CROSS -->
  </button>
  <a-modal
    v-model:visible="formIsVisible"
    :closable="false"
    :footer="null"
    class="dialog"
    :style="{
      position: 'sticky',
      left: formLeft + 'px',
      top: formTop + 'px',
    }"
    @ok="onSubmit"
  >
    <div>
      <a-config-provider :direction="dir">
        <span class="show-as-text">
          <!-- https://www.antdv.com/components/input -->
          <a-input
            v-model:value="newValue"
            placeholder="Add a translation"
            ref="inputToFocus"
            @keydown.enter="onSubmit"
            @change="handleTextChange"
          />
          <span v-if="insertAndShowHiddenEnabled" class="insert-menu">
            &nbsp;
            <a-tooltip placement="bottomLeft">
              <template #title>{{ "Insert special characters" }}</template>
              <a-button size="small" shape="circle" @click="openInsertMenu">
                ⎀
                <!-- U+2380 INSERTION SYMBOL -->
              </a-button>
            </a-tooltip>
          </span>
          <AddValueCharMenu
            v-if="insertMenuIsVisible"
            :key="componentKeyInsert"
            v-model="chosenChar"
            @change="insertMenuOnChange"
            @isVisible="insertMenuIsVisible"
            ref="addValueCharMenuRef"
          />
        </span>
      </a-config-provider>
      <span class="tag-area" v-show="useTags && newValue">
        <a-config-provider :direction="dir">
          <div v-show="tagMode === TAG_MODE_MENUS">
            <component
              :is="AddValueTags"
              :key="componentKeyMenus"
              v-model="newValue"
              @change="handleTagsChange"
              ref="addValueTagsRef"
            />
          </div>
          <template v-if="tagMode === TAG_MODE_EDIT">
            <component
              :is="AddValueTagsEdit"
              :key="componentKeyEdit"
              v-model="newValue"
              @change="handleTagsChange"
            />
          </template>
          <template v-else-if="tagMode === TAG_MODE_BASIC">
            <component
              :is="AddValueTagsBasic"
              :key="componentKeyBasic"
              v-model="newValue"
            />
          </template>
        </a-config-provider>
      </span>
    </div>

    <div class="button-container">
      <span v-if="insertAndShowHiddenEnabled">
        <a-tooltip placement="bottom">
          <template #title>{{ "Show hidden" }}</template>
          <span @click="toggleTags">
            <eye-outlined v-if="useTags" class="eyeIcon" />
            <eye-invisible-outlined v-else class="eyeIcon"
          /></span>
        </a-tooltip>
        &nbsp;
      </span>
      <a-tooltip placement="bottom">
        <template #title>{{ "Input a copy of the English value" }}</template>
        <a-button @click="onEnglish">→English</a-button>
      </a-tooltip>
      &nbsp;
      <a-tooltip placement="bottom">
        <template #title>{{ "Input a copy of the winning value" }}</template>
        <a-button @click="onWinning">→Winning</a-button>
      </a-tooltip>
      &nbsp;
      <a-tooltip placement="bottom">
        <template #title>{{ "Vote for missing" }}</template>
        <a-button @click="voteForMissing" v-if="showVoteForMissing">
          {{ cldrConstants.VOTE_FOR_MISSING }}
        </a-button>
      </a-tooltip>
      &nbsp;
      <a-button type="cancel" @click="onCancel">Cancel</a-button>
      &nbsp;
      <a-button type="primary" @click="onSubmit">Submit</a-button>
    </div>
    <!-- This dialog is displayed only if user Shift-clicks on Cancel, to enable experimental tag features for testing/debugging -->
    <a-modal
      v-model:visible="formHasTagOptions"
      width="30ch"
      :closable="true"
      :footer="null"
    >
      <a-radio-group v-model:value="tagMode">
        <a-radio :value="TAG_MODE_NONE"> no tags </a-radio><br />
        <a-radio :value="TAG_MODE_BASIC"> basic tags </a-radio><br />
        <a-radio :value="TAG_MODE_MENUS"> tags with menus </a-radio><br />
        <a-radio :value="TAG_MODE_EDIT"> tags with editing </a-radio><br />
      </a-radio-group>
    </a-modal>
  </a-modal>
</template>

<script setup>
import { nextTick, ref } from "vue";

// https://www.antdv.com/components/icon
import { EyeInvisibleOutlined } from "@ant-design/icons-vue";
import { EyeOutlined } from "@ant-design/icons-vue";

// Three kinds of "tags" are supported: basic (read-only), editable, and menu-editable (menu for special characters)
import AddValueTagsBasic from "./AddValueTagsBasic.vue";
import AddValueTagsEdit from "./AddValueTagsEdit.vue";
import AddValueTags from "./AddValueTags.vue";
import AddValueCharMenu from "./AddValueCharMenu.vue";

import * as cldrAddValue from "../esm/cldrAddValue.mjs";
import * as cldrChar from "../esm/cldrChar.mjs";
import * as cldrConstants from "../esm/cldrConstants.mjs";
import * as cldrLoad from "../esm/cldrLoad.mjs";
import * as cldrNotify from "../esm/cldrNotify.mjs";
import * as cldrStatus from "../esm/cldrStatus.mjs";

const DEBUG = false;

/**
 * If TEST_ALTERNATIVE_MODES is true and the user Shift-clicks on the Cancel button, a dialog
 * appears with radio buttons to choose a different tag mode. This is for development testing,
 * with the expectation that alternative modes may be appropriate for special kinds of path,
 * such as exemplars and annotations.
 */
const TEST_ALTERNATIVE_MODES = false;

const TAG_MODE_NONE = 0; // tags not displayed
const TAG_MODE_BASIC = 1; // basic tags
const TAG_MODE_MENUS = 2; // tags have menus to switch characters
const TAG_MODE_EDIT = 3; // tags can be edited

const tagMode = ref(TAG_MODE_NONE);

/**
 * If true, a tag view is shown in addition to the normal text view
 */
const useTags = ref(false);
const userTurnedOffTags = ref(false);

const xpstrid = ref(""); // xpath string id
const newValue = ref("");
const formLeft = ref(0);
const formTop = ref(0);
const formIsVisible = ref(false);
const insertMenuIsVisible = ref(false);
const inputToFocus = ref(null);
const formHasTagOptions = ref(false);
const componentKeyInsert = ref(0);
const componentKeyMenus = ref(0);
const componentKeyEdit = ref(0);
const componentKeyBasic = ref(0);
const chosenChar = ref(null);
const insertAndShowHiddenEnabled = ref(false);

const showVoteForMissing = ref(
  cldrStatus.getPermissions()?.userCanVoteForMissing
);

const { dir } = defineProps(["dir"]);

function setXpathStringId(id, pathUsesUnicodeSet) {
  xpstrid.value = id;
  const ENABLE_TAGS = false;
  // TODO: effectively restore ENABLE_TAGS to true. Currently some features
  // are disabled due to failure of getInputElement below, which used to work
  // but now fails presumably due to recent changes in ant/vue.
  // Reference: https://unicode-org.atlassian.net/browse/CLDR-19977
  if (ENABLE_TAGS) {
    insertAndShowHiddenEnabled.value = !pathUsesUnicodeSet;
  }
}

function showModal(event) {
  if (cldrStatus.getCurrentId() !== xpstrid.value) {
    cldrLoad.updateCurrentId(xpstrid.value);
  }

  // Use the coordinates of the button's top-left corner
  formLeft.value = event.clientX - event.offsetX;
  formTop.value = event.clientY - event.offsetY;
  setValue("");
  formIsVisible.value = true;
  cldrAddValue.setFormIsVisible(true, xpstrid.value);
  if (DEBUG) {
    console.log("AddValue.showModal: calling nextTick(focusInput)");
  }
  nextTick(focusInput);
}

function setValue(s) {
  newValue.value = s;
  handleTextChange();
}

function onEnglish() {
  setValue(cldrAddValue.getEnglish(xpstrid.value));
}

function onWinning() {
  setValue(cldrAddValue.getWinning(xpstrid.value));
}

function onCancel(event) {
  if (TEST_ALTERNATIVE_MODES && event.shiftKey) {
    formHasTagOptions.value = true;
    return;
  }
  formIsVisible.value = false;
  cldrAddValue.setFormIsVisible(false, xpstrid.value);
}

function onSubmit() {
  formIsVisible.value = false;
  cldrAddValue.setFormIsVisible(false, xpstrid.value);
  if (newValue.value) {
    cldrAddValue.sendRequest(xpstrid.value, newValue.value);
  }
}

function voteForMissing() {
  setValue(cldrConstants.VOTE_FOR_MISSING);
}

function handleTagsChange() {
  // Incrementing the componentKeyEdit forces re-rendering. Otherwise reactive update
  // fails for unknown reasons under some circumstances. For example, when a tag is
  // deleted, if re-rendering is not forced, sometimes two adjacent [+] controls are
  // displayed, which should not be the case. Reference:
  // https://michaelnthiessen.com/force-re-render/#better-way-you-can-use-forceupdate
  componentKeyEdit.value++;
  componentKeyMenus.value++;
}

function handleTextChange() {
  componentKeyEdit.value++;
  componentKeyBasic.value++;
  componentKeyMenus.value++;
  showHiddenIfSpecial();
}

/**
 * Turn on "show hidden" (useTags) if there is a special character other than SP " " (U+0020),
 * but not if the user manually turned if off previously.
 */
function showHiddenIfSpecial() {
  if (!userTurnedOffTags.value && !useTags.value) {
    const charArray = cldrChar.split(newValue.value);
    for (let c of charArray) {
      if (cldrChar.shouldDisplayAsTag(c)) {
        useTags.value = true;
        handleTagsCheckboxChange();
        break;
      }
    }
  }
}

function toggleTags() {
  useTags.value = !useTags.value;
  if (!useTags.value) {
    userTurnedOffTags.value = true;
  }
  handleTagsCheckboxChange();
}

function handleTagsCheckboxChange() {
  tagMode.value = useTags.value ? TAG_MODE_MENUS : TAG_MODE_NONE;
}

function openInsertMenu(event) {
  if (DEBUG) {
    console.log(
      "openInsertMenu: insertMenuIsVisible.value = " +
        insertMenuIsVisible.value +
        "; setting to true"
    );
  }
  insertMenuIsVisible.value = true;
  componentKeyInsert.value++;
}

function insertMenuOnChange() {
  if (!chosenChar.value) {
    if (DEBUG) {
      console.log(
        "AddValue.insertMenuOnChange: doing nothing since no chosenChar.value"
      );
    }
    return;
  }
  const input = getInputElement();
  if (!input) {
    return;
  }
  const textBefore = newValue.value;
  const textAfter =
    textBefore.slice(0, input.selectionStart) +
    chosenChar.value +
    textBefore.slice(input.selectionEnd);
  input.setRangeText(chosenChar.value);
  setValue(textAfter);
  const insertionPoint = input.selectionStart + chosenChar.value.length;
  if (DEBUG) {
    console.log(
      "AddValue.insertMenuOnChange: insertionPoint = " +
        insertionPoint +
        "; insertMenuIsVisible = " +
        insertMenuIsVisible.value +
        ": chosenChar.value = " +
        chosenChar.value
    );
  }
  nextTick(focusInputAndSetRange(insertionPoint));
}

function focusInput() {
  const input = getInputElement();
  if (input) {
    input.focus();
    if (DEBUG) {
      console.log("AddValue.focusInput: called input.focus");
    }
  }
}

function focusInputAndSetRange(insertionPoint) {
  const input = getInputElement();
  if (input) {
    input.focus();
    if (DEBUG) {
      console.log(
        "AddValue.focusInputAndSetRange: before setSelectionRange, input.selectionStart = " +
          input.selectionStart +
          "; input.selectionEnd = " +
          input.selectionEnd +
          "; insertionPoint = " +
          insertionPoint
      );
    }
    input.setSelectionRange(insertionPoint, insertionPoint);
    if (DEBUG) {
      console.log(
        "AddValue.focusInputAndSetRange: after setSelectionRange, input.selectionStart = " +
          input.selectionStart +
          "; input.selectionEnd = " +
          input.selectionEnd +
          "; insertionPoint = " +
          insertionPoint
      );
    }
  }
}

function getInputElement() {
  // inputToFocus.value.input needs to support standard properties, methods, and
  // events for HTMLInputElement. Since this support is not very clearly documented
  // at https://www.antdv.com/components/input we confirm and encapsulate it here.
  const input = inputToFocus.value?.input;
  const errMessage = "Input implementation error";
  if (!input) {
    cldrNotify.error(errMessage, "Element not found");
  } else if (false && !(input instanceof HTMLInputElement)) {
    // TODO: solve failure here. Currently some features are disabled; see insertAndShowHiddenEnabled, which
    // must stay false until this is fixed.  This code used to work. input instanceof HTMLInputElement was true;
    // now it is false; ant/vue changed? Reference: https://unicode-org.atlassian.net/browse/CLDR-19977
    let chain = "";
    let current = input;
    while (current !== null) {
      chain += current + " ";
      current = Object.getPrototypeOf(current);
    }
    // chain = "[object Object] [object Object]" -- not very helpful
    cldrNotify.error(
      errMessage,
      "Element is not an input element; prototype chain = " + chain
    );
  }
  return input;
}

defineExpose({
  setXpathStringId,
});
</script>

<style scoped>
.button-container {
  display: flex;
  justify-content: space-between;
  margin-top: 1em;
}

.plus {
  font-size: 118%;
  border-radius: 4px;
  padding: 6px 12px;
  color: #fff;
  background-color: #428bca;
  border: 1px solid #345578;
}

.show-as-text {
  display: flex;
  align-items: stretch;
  flex-wrap: nowrap;
}

.insert-menu {
  display: flex;
}

.tag-area {
  display: flex;
  align-items: stretch;
  flex-wrap: wrap;
  margin: 1em 0; /* top left = bottom right */
  background-color: #dff;
  border: 1px solid #0ff;
  border-radius: 2px; /* like Ant a-input */
}

.eyeIcon {
  color: black;
  font-size: larger;
}
</style>
