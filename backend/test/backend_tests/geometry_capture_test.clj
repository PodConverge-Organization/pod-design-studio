(ns backend-tests.geometry-capture-test
  (:require
   [app.binfile.common :as bfc]
   [app.common.features :as features]
   [app.common.types.page :as ctp]
   [app.common.types.shape :as cts]
   [app.common.uuid :as uuid]
   [app.db :as db]
   [app.rpc.commands.files :as files]
   [app.rpc.commands.teams :as teams]
   [clojure.test :as t]))

(defn- scene []
  (let [board-id (uuid/next)
        object-id (uuid/next)
        page (ctp/make-empty-page {})
        board (cts/setup-shape {:id board-id :type :frame :x 100 :y -30 :width 400 :height 300
                                :parent-id uuid/zero :frame-id uuid/zero :shapes [object-id]})
        object (cts/setup-shape {:id object-id :type :rect :x 120 :y -10 :width 40 :height 60
                                 :parent-id board-id :frame-id board-id})]
    {:board-id board-id :object-id object-id
     :page (update page :objects assoc board-id board object-id object)}))

(defn- get-page [scene capture-version revn]
  (let [file-id (uuid/next)
        page (:page scene)
        file {:id file-id :project-id (uuid/next) :revn revn :vern 4 :features #{}
              :data {:pages [(:id page)] :pages-index {(:id page) page}}}
        params (cond-> {:file-id file-id :page-id (:id page) :profile-id (uuid/next)
                        :object-id (:object-id scene) :features #{}}
                 capture-version (assoc :capture-geometry capture-version :geometry-board-id (:board-id scene)))]
    (with-redefs [bfc/get-file-permissions (constantly {:can-read true})
                  bfc/get-file (fn [_ requested-id & {:keys [read-only? lock-for-share?]}]
                                 (t/is (= file-id requested-id))
                                 (t/is read-only?)
                                 (t/is (= (boolean capture-version) lock-for-share?))
                                 file)
                  db/get (fn [_ table _] (if (= table :project) {:team-id (uuid/next)} {}))
                  teams/decode-row identity
                  features/get-team-enabled-features (constantly #{})
                  features/check-client-features! (fn [value _] value)
                  features/check-file-features! (fn [value _] value)]
      (files/get-page {::db/conn nil} params))))

(t/deftest capture-retains-the-board-and-revision-from-the-page-before-pruning
  (let [scene (scene)
        result (get-page scene 1 17)]
    (t/is (= #{(:object-id scene)} (set (keys (:objects result)))))
    (t/is (= 100 (get-in result [:geometry-capture :board :x])))
    (t/is (= -10 (get-in result [:geometry-capture :print-area :y])))
    (t/is (= 17 (get-in result [:geometry-capture :source :revn])))
    (t/is (= 18 (get-in (get-page scene 1 18) [:geometry-capture :source :revn])))))

(t/deftest ordinary-page-export-retains-its-existing-pruning-contract
  (let [scene (scene) result (get-page scene nil 17)]
    (t/is (= #{(:object-id scene)} (set (keys (:objects result)))))
    (t/is (not (contains? result :geometry-capture)))))

(t/deftest a-missing-original-board-is-not-reconstructed
  (let [scene (scene)]
    (t/is (thrown? clojure.lang.ExceptionInfo
                   (get-page (assoc scene :board-id (uuid/next)) 1 17)))))
