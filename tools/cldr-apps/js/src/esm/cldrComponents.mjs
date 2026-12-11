import { App } from "vue";

/**
 * This file lists all of the components which are automatically available to
 * CLDR .vue templates.
 *
 * See ../index.js for css imports.
 */

// local components
import CldrError from "../views/CldrError.vue";
import CldrValue from "../views/CldrValue.vue";
import LoginButton from "../views/LoginButton.vue";
import OverallErrors from "../views/OverallErrors.vue";
import ReportResponse from "../views/ReportResponse.vue";
import SearchButton from "../views/SearchButton.vue";
import SignCla from "../views/SignCla.vue";

// 3rd party component(s)

import {
  Alert,
  Avatar,
  Button,
  Card,
  Checkbox,
  Col,
  Collapse,
  CollapsePanel,
  ConfigProvider,
  Drawer,
  Form,
  Input,
  List,
  Menu,
  MenuItem,
  Modal,
  Popover,
  Progress,
  Radio,
  Row,
  Select,
  Spin,
  Steps,
  Tag,
  Textarea,
  Timeline,
  Tooltip,
  UploadDragger,
} from "ant-design-vue";

import {
  CheckCircleOutlined,
  SyncOutlined,
  CloseCircleOutlined,
  ExclamationCircleOutlined,
  ClockCircleOutlined,
  MinusCircleOutlined,
} from "@ant-design/icons-vue";

import VueVirtualScroller from "vue-virtual-scroller";
// Note: 'notification' is a function and is imported as a function in cldrVue.mjs,
// or within a specific app.

/**
 * add any Vue components needed here.
 * @param {App} app
 */
function setup(app) {
  // example:
  // app.component('SomeComponent', SomeComponent)
  // Keep this list sorted

  // we use a- to denote ant components and cldr- to denote cldr components
  app.component("a-alert", Alert);
  app.component("a-avatar", Avatar);
  app.component("a-button", Button);
  app.component("a-card", Card);
  app.component("a-checkbox", Checkbox);
  app.component("a-col", Col);
  app.component("a-collapse-panel", CollapsePanel);
  app.component("a-collapse", Collapse);
  app.component("a-config-provider", ConfigProvider);
  app.component("a-drawer", Drawer);
  app.component("a-form-item", Form.Item);
  app.component("a-form", Form);
  app.component("a-input-password", Input.Password);
  app.component("a-input-search", Input.Search);
  app.component("a-input", Input);
  app.component("a-list-item-meta", List.Item.Meta);
  app.component("a-list-item", List.Item);
  app.component("a-list", List);
  app.component("a-menu", Menu);
  app.component("a-menu-item", MenuItem);
  app.component("a-modal", Modal);
  app.component("a-popover", Popover);
  app.component("a-progress", Progress);
  app.component("a-radio-group", Radio.Group);
  app.component("a-radio", Radio);
  app.component("a-row", Row);
  app.component("a-select", Select);
  app.component("a-select-option", Select.Option);
  app.component("a-spin", Spin);
  app.component("a-step", Steps.Step);
  app.component("a-steps", Steps);
  app.component("a-tag", Tag);
  app.component("a-textarea", Textarea);
  app.component("a-timeline-item", Timeline.Item);
  app.component("a-timeline", Timeline);
  app.component("a-tooltip", Tooltip);
  app.component("a-upload-dragger", UploadDragger);
  app.component("icon-check-circle-outlined", CheckCircleOutlined);
  app.component("icon-sync-outlined", SyncOutlined);
  app.component("icon-close-circle-outlined", CloseCircleOutlined);
  app.component("icon-exclamation-circle-outlined", ExclamationCircleOutlined);
  app.component("icon-clock-circle-outlined", ClockCircleOutlined);
  app.component("icon-minus-circle-outlined", MinusCircleOutlined);
  app.component("cldr-error", CldrError);
  app.component("cldr-loginbutton", LoginButton);
  app.component("cldr-overall-errors", OverallErrors);
  app.component("cldr-report-response", ReportResponse);
  app.component("cldr-searchbutton", SearchButton);
  app.component("cldr-value", CldrValue);
  app.component("cldr-cla", SignCla);

  // some plugins we can pull in wholesale
  app.use(VueVirtualScroller);
}

export { setup };
