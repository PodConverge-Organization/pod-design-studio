;; This Source Code Form is subject to the terms of the Mozilla Public
;; License, v. 2.0. If a copy of the MPL was not distributed with this
;; file, You can obtain one at http://mozilla.org/MPL/2.0/.
;;
;; Copyright (c) KALEIDOS INC Sucursal en España SL

(ns app.renderer.bitmap
  "A bitmap renderer."
  (:require
   [app.browser :as bw]
   [app.common.logging :as l]
   [app.common.uri :as u]
   [app.config :as cf]
   [app.renderer.geometry :as geo]
   [app.util.mime :as mime]
   [app.util.shell :as sh]
   [cuerdas.core :as str]
   [promesa.core :as p]))

(defn export-query
  [{:keys [file-id page-id share-id objects skip-children is-wasm scale capture-geometry geometry-board-id]}]
  (cond-> {:file-id file-id :page-id page-id :share-id share-id
           :object-id (if capture-geometry (:id (first objects)) (mapv :id objects))
           :route "objects" :skip-children skip-children
           :wasm (when is-wasm "true") :scale scale}
    capture-geometry (assoc :capture-geometry capture-geometry :geometry-board-id geometry-board-id)))

(defn render
  [{:keys [file-id page-id token scale type objects is-wasm
           capture-geometry geometry-board-id] :as params} on-object]
  (letfn [(prepare-options [uri]
            #js {:screen #js {:width bw/default-viewport-width
                              :height bw/default-viewport-height}
                 :viewport #js {:width bw/default-viewport-width
                                :height bw/default-viewport-height}
                 :locale "en-US"
                 :storageState #js {:cookies (bw/create-cookies uri {:token token})}
                 :deviceScaleFactor (if is-wasm 1 scale) ;; wasm won't use deviceScaleFactor
                 :userAgent bw/default-user-agent})

          (render-object [page {:keys [id] :as object}]
            (p/let [path (sh/tempfile :prefix "penpot.tmp.bitmap." :suffix (mime/get-extension type))
                    node (bw/select page (str/concat "#screenshot-" id))]
              (bw/wait-for node)
              (let [screenshot (fn []
                                 (case type
                                   :png (bw/screenshot node {:omit-background? true :type type :path path})
                                   :jpeg (bw/screenshot node {:omit-background? false :type type :path path})
                                   :webp (p/let [png-path (sh/tempfile :prefix "penpot.tmp.bitmap." :suffix ".png")]
                                           (bw/screenshot node {:omit-background? true :type :png :path png-path})
                                           (sh/run-cmd! (str "convert " png-path " -quality 100 WEBP:" path)))))]
                (p/let [capture (if capture-geometry
                                  (geo/capture! node type scale
                                                {:file-id (str file-id) :page-id (str page-id)
                                                 :object-id (str id) :board-id (str geometry-board-id)}
                                                screenshot)
                                  (p/do (screenshot) nil))]
                  (on-object (cond-> (assoc object :path path)
                               capture (assoc :geometry-capture capture)))))))

          (render [uri page]
            (l/info :uri uri)
            (p/do
              ;; navigate to the page and perform basic setup
              (bw/nav! page (str uri))
              (bw/sleep page 1000) ; the good old fix with sleep
              (bw/wait-for-fonts page)
              (bw/eval! page (js* "() => document.body.style.background = 'transparent'"))

              ;; take the screnshot of requested objects, one by one
              (p/run (partial render-object page) objects)
              nil))]

    (p/let [params (export-query params)
            uri    (-> (cf/get-internal-uri)
                       (u/ensure-path-slash)
                       (u/join "render.html")
                       (assoc :query (u/map->query-string params)))]
      (bw/exec! (prepare-options uri) (partial render uri)))))
